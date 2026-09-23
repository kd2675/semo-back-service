package semo.back.service.feature.mentoring.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.mentoring.vo.MentoringContracts.*;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.profile.biz.ProfileUserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_mentoring_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_mentoring_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubMentoringServiceIntegrationTest {
    @Autowired ClubMentoringService service;
    @Autowired MentoringProgramRepository programs;
    @Autowired MentoringEnrollmentRepository enrollments;
    @Autowired MentoringMatchRepository matches;
    @Autowired MentoringEventRepository events;
    @MockitoSpyBean MentoringOperationRepository operations;
    @Autowired ClubService clubs;
    @Autowired ClubFeatureService features;
    @Autowired ProfileUserService users;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubPositionRepository positions;
    @Autowired ClubPositionPermissionRepository grants;
    @Autowired ClubMemberPositionRepository positionsAssigned;
    @Autowired ClubNotificationRepository notifications;
    @Autowired EntityManagerFactory entityManagerFactory;
    private Long clubId;
    private Long otherClubId;
    private String owner;
    private String mentor;
    private String mentee;
    private String other;
    private Long mentorId;
    private Long menteeId;
    private Long otherId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalog);
        owner = "mentoring-owner-" + key();
        mentor = "mentoring-mentor-" + key();
        mentee = "mentoring-mentee-" + key();
        other = "mentoring-other-" + key();
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "멘토링 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        otherClubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "다른 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        enable(clubId, true);
        enable(otherClubId, true);
        mentorId = addMember(mentor);
        menteeId = addMember(mentee);
        otherId = addMember(other);
    }

    @AfterEach
    void clearRecords() {
        reset(operations);
        operations.deleteAll();
        events.deleteAll();
        matches.deleteAll();
        enrollments.deleteAll();
        programs.deleteAll();
    }

    @Test
    void proposalReservesCapacity_bothAcceptBeforeActive_andRematchCreatesFreshConsent() {
        Long program = program(1, 1);
        Long mentorEnrollment = enroll(program, mentor, "MENTOR"),
                menteeEnrollment = enroll(program, mentee, "MENTEE");
        Long match = propose(program, mentorEnrollment, menteeEnrollment);

        assertThat(detail(program, other, false).program().occupiedPairs()).isEqualTo(1);
        assertThat(matches.findById(match).orElseThrow().getResponseDueDate())
                .isEqualTo(today().plusDays(7));
        assertThat(matchCommand(program, mentor, "ACCEPT_MATCH", match).toStatusCode())
                .isEqualTo("PROPOSED");
        assertThat(matchCommand(program, mentee, "ACCEPT_MATCH", match).toStatusCode())
                .isEqualTo("ACTIVE");
        assertThat(detail(program, mentor, false).matches().getFirst().allowedActions())
                .containsExactly("END_MATCH");

        matchCommand(program, mentee, "END_MATCH", match);

        assertThat(detail(program, other, false).program().availablePairs()).isEqualTo(1);

        Long next = propose(program, mentorEnrollment, menteeEnrollment);

        assertThat(next).isNotEqualTo(match);
        assertThat(matches.findById(next).orElseThrow().isMentorAccepted()).isFalse();
        assertThat(matches.findById(next).orElseThrow().isMenteeAccepted()).isFalse();
        assertThat(matches.findById(match).orElseThrow().getStatusCode()).isEqualTo("ENDED");
    }

    @Test
    void privateEnrollmentNotesAreNeverCopiedIntoSharedProposal_orUnrelatedMemberLists() {
        Long program = program(2, 1);
        Long mentorEnrollment = enroll(program, mentor, "MENTOR"),
                menteeEnrollment = enroll(program, mentee, "MENTEE");
        Long match = propose(program, mentorEnrollment, menteeEnrollment);
        Detail unrelated = detail(program, other, false);

        assertThat(unrelated.enrollments()).isEmpty();
        assertThat(unrelated.matches()).isEmpty();
        assertThat(unrelated.events()).extracting(Event::actionCode).containsExactly("CREATE");
        assertThat(unrelated.events())
                .allSatisfy(
                        row -> {
                            assertThat(row.actorName()).isEmpty();
                            assertThat(row.note()).isEmpty();
                            assertThat(row.mentorName()).isEmpty();
                            assertThat(row.menteeName()).isEmpty();
                        });

        Detail participant = detail(program, mentor, false);

        assertThat(participant.enrollments())
                .singleElement()
                .satisfies(row -> assertThat(row.id()).isEqualTo(mentorEnrollment));
        assertThat(participant.events()).noneMatch(row -> row.note().equals("MENTEE 비공개 신청 사유"));
        assertThat(participant.matches())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.id()).isEqualTo(match);
                            assertThat(row.note()).isEqualTo("양쪽에게 공개한 학습 목표");
                        });
        assertThat(notifications.findAll())
                .noneMatch(
                        row ->
                                row.getMessage().contains("비공개 신청 사유")
                                        || row.getMessage().contains("양쪽에게 공개한 학습 목표"));
        assertThat(notifications.findAll())
                .anyMatch(
                        row ->
                                row.getTargetPath()
                                        .contains("programId=" + program + "&matchId=" + match));
    }

    @Test
    void operationalViewCanInspectCandidates_butCannotCreateProposeOrRespondForParticipants() {
        Long program = program(2, 1);
        Long a = enroll(program, mentor, "MENTOR"), b = enroll(program, mentee, "MENTEE");

        grant(otherId, ClubCapability.MENTORING_VIEW);

        assertThat(service.getCandidates(clubId, program, other, 0, 0).mentors()).hasSize(1);
        assertThat(detail(program, other, true).enrollments()).hasSize(2);
        assertThatThrownBy(() -> service.saveProgram(clubId, null, other, metadata(2, 1, null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> run(program, other, proposalBody(program, a, b)))
                .isInstanceOf(SemoException.ForbiddenException.class);

        Long match = propose(program, a, b);

        assertThat(detail(program, owner, true).matches().getFirst().allowedActions())
                .doesNotContain("ACCEPT_MATCH", "DECLINE_MATCH");
        assertThatThrownBy(() -> matchCommand(program, owner, "ACCEPT_MATCH", match))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> matchCommand(program, owner, "DECLINE_MATCH", match))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> withdraw(program, other, a))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void privateTargetScopeReturns404_beforeRelationshipStateOrRoleChecks() {
        Long program = program(2, 1);
        Long a = enroll(program, mentor, "MENTOR"),
                b = enroll(program, mentee, "MENTEE"),
                match = propose(program, a, b);

        assertThatThrownBy(() -> withdraw(program, other, a))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        for (String action :
                List.of(
                        "ACCEPT_MATCH",
                        "DECLINE_MATCH",
                        "END_MATCH",
                        "CANCEL_MATCH",
                        "EXPIRE_MATCH")) {
            assertThatThrownBy(() -> matchCommand(program, other, action, match))
                    .isInstanceOf(SemoException.ResourceNotFoundException.class);
        }

        assertThatThrownBy(() -> service.getDetail(clubId, program, other, false, 0, 0, 0, match))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getCandidates(clubId, program, mentor, 0, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void oneEnrolledRolePerPerson_requiresWithdrawalBeforeChangingRole_andPreservesHistory() {
        Long program = program(2, 1);
        Long first = enroll(program, mentor, "MENTOR");

        assertThatThrownBy(() -> enroll(program, mentor, "MENTEE"))
                .isInstanceOf(SemoException.ConflictException.class);

        withdraw(program, mentor, first);

        Long next = enroll(program, mentor, "MENTEE");

        assertThat(next).isNotEqualTo(first);
        assertThat(enrollments.findById(first).orElseThrow().getRoleCode()).isEqualTo("MENTOR");
        assertThat(enrollments.findById(first).orElseThrow().getStatusCode())
                .isEqualTo("WITHDRAWN");
        assertThat(detail(program, mentor, false).enrollments()).hasSize(2);
    }

    @Test
    void liveProposalAndActiveRelationshipBlockWithdrawal_andTerminalReleasesRegistration() {
        Long program = program(2, 1);
        Long a = enroll(program, mentor, "MENTOR"),
                b = enroll(program, mentee, "MENTEE"),
                match = propose(program, a, b);

        assertThatThrownBy(() -> withdraw(program, mentor, a))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> withdraw(program, owner, b))
                .isInstanceOf(SemoException.ConflictException.class);

        activate(program, match);

        assertThatThrownBy(() -> withdraw(program, mentee, b))
                .isInstanceOf(SemoException.ConflictException.class);

        matchCommand(program, owner, "END_MATCH", match);
        withdraw(program, mentor, a);

        assertThat(enrollments.findById(a).orElseThrow().getStatusCode()).isEqualTo("WITHDRAWN");
        assertThat(matches.findById(match).orElseThrow().getMentorEnrollmentId()).isEqualTo(a);
    }

    @Test
    void proposedRelationshipsReserveProgramCapacity_evenWithoutEitherAcceptance() {
        Long program = program(1, 1);
        Long a = enroll(program, mentor, "MENTOR"),
                b = enroll(program, mentee, "MENTEE"),
                c = enroll(program, other, "MENTEE");
        Long match = propose(program, a, b);

        assertThatThrownBy(() -> propose(program, a, c))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(program, owner, true).program().allowedActions())
                .doesNotContain("PROPOSE_MATCH", "CLOSE_PROGRAM");

        matchCommand(program, owner, "CANCEL_MATCH", match);

        assertThat(propose(program, a, c)).isNotEqualTo(match);
    }

    @Test
    void mentorCapacityAndSingleMenteeRelationship_areSeparateFromProgramCapacity() {
        Long program = program(3, 1);
        Long a = enroll(program, mentor, "MENTOR"),
                b = enroll(program, mentee, "MENTEE"),
                c = enroll(program, other, "MENTEE");
        Long secondMentor = enroll(program, owner, "MENTOR");
        Long first = propose(program, a, b);

        assertThatThrownBy(() -> propose(program, a, c))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> propose(program, secondMentor, b))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(propose(program, secondMentor, c)).isNotNull();
        assertThat(matches.findById(first).orElseThrow().getStatusCode()).isEqualTo("PROPOSED");
    }

    @Test
    void crossProgramParticipationDoesNotConsumeOtherProgramsCapacity() {
        Long first = program(1, 1), second = program(1, 1);
        Long a = enroll(first, mentor, "MENTOR"), b = enroll(first, mentee, "MENTEE");

        propose(first, a, b);

        Long c = enroll(second, mentor, "MENTOR"), d = enroll(second, mentee, "MENTEE");

        propose(second, c, d);

        assertThat(matches.countPendingResponse(clubId, menteeId, today())).isEqualTo(2);
    }

    @Test
    void concurrentLastPairProposals_haveOneWinnerAndNoPartialReservedRelation() throws Exception {
        Long program = program(1, 1);
        Long a = enroll(program, mentor, "MENTOR"),
                b = enroll(program, mentee, "MENTEE"),
                c = enroll(program, other, "MENTEE");
        EventRequest first = proposalBody(program, a, b), second = proposalBody(program, a, c);

        assertThat(
                        concurrently(
                                () -> run(program, owner, first),
                                () -> run(program, owner, second)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(matches.countLiveProgram(program, null)).isEqualTo(1);
        assertThat(matches.findAll()).hasSize(1);
    }

    @Test
    void simultaneousParticipantAcceptance_preservesOneConsent_thenFreshRetryCompletesBoth()
            throws Exception {
        Long program = program(1, 1), match = pair(program);
        EventRequest first = matchBody(program, "ACCEPT_MATCH", match),
                second = matchBody(program, "ACCEPT_MATCH", match);

        assertThat(
                        concurrently(
                                () -> run(program, mentor, first),
                                () -> run(program, mentee, second)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        MentoringMatch pending = matches.findById(match).orElseThrow();

        assertThat(pending.isMentorAccepted() ^ pending.isMenteeAccepted()).isTrue();

        String acceptedActor = pending.isMentorAccepted() ? mentor : mentee;
        EventRequest acceptedBody = pending.isMentorAccepted() ? first : second;
        Event original = run(program, acceptedActor, acceptedBody);

        assertThatThrownBy(() -> matchCommand(program, acceptedActor, "ACCEPT_MATCH", match))
                .isInstanceOf(SemoException.ConflictException.class);

        matchCommand(program, pending.isMentorAccepted() ? mentee : mentor, "ACCEPT_MATCH", match);

        assertThat(matches.findById(match).orElseThrow().getStatusCode()).isEqualTo("ACTIVE");
        assertThat(run(program, acceptedActor, acceptedBody)).isEqualTo(original);
    }

    @Test
    void acceptanceAndDeclineRace_cannotResurrectTerminalRelationship() throws Exception {
        Long program = program(1, 1), match = pair(program);

        matchCommand(program, mentor, "ACCEPT_MATCH", match);

        EventRequest accept = matchBody(program, "ACCEPT_MATCH", match),
                decline = matchBody(program, "DECLINE_MATCH", match);

        assertThat(
                        concurrently(
                                () -> run(program, mentee, accept),
                                () -> run(program, mentor, decline)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        MentoringMatch row = matches.findById(match).orElseThrow();

        assertThat(row.getStatusCode()).isIn("ACTIVE", "DECLINED");
        assertThat(matches.countLiveProgram(program, null))
                .isEqualTo(row.getStatusCode().equals("ACTIVE") ? 1 : 0);
    }

    @Test
    void responseDeadlineIsInclusive_andExpiryRequiresTheFollowingKoreanDate() {
        Long program = program(1, 1), match = pair(program);

        due(match, today());

        assertThatThrownBy(() -> matchCommand(program, owner, "EXPIRE_MATCH", match))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(program, mentor, false).matches().getFirst().allowedActions())
                .contains("ACCEPT_MATCH");

        activate(program, match);

        assertThat(matches.findById(match).orElseThrow().getStatusCode()).isEqualTo("ACTIVE");
    }

    @Test
    void overdueProposalKeepsReservation_untilExplicitExpiryOrParticipantDecline() {
        Long program = program(1, 1), match = pair(program);

        due(match, today().minusDays(1));

        assertThat(detail(program, owner, true).program().occupiedPairs()).isEqualTo(1);
        assertThat(matches.countOverdue(clubId, today())).isEqualTo(1);
        assertThat(home(mentor, false).pendingCount()).isZero();
        assertThat(detail(program, mentor, false).matches().getFirst().allowedActions())
                .containsExactly("DECLINE_MATCH");
        assertThatThrownBy(() -> matchCommand(program, mentor, "ACCEPT_MATCH", match))
                .isInstanceOf(SemoException.ConflictException.class);

        matchCommand(program, owner, "EXPIRE_MATCH", match);

        assertThat(detail(program, owner, true).program().availablePairs()).isEqualTo(1);
        assertThat(enrollments.countWaiting(clubId, null)).isEqualTo(2);

        Long next =
                propose(
                        program,
                        matches.findById(match).orElseThrow().getMentorEnrollmentId(),
                        matches.findById(match).orElseThrow().getMenteeEnrollmentId());

        due(next, today().minusDays(1));

        assertThat(matchCommand(program, mentor, "DECLINE_MATCH", next).toStatusCode())
                .isEqualTo("DECLINED");
    }

    @Test
    void acceptedPartyCanDeclineWhileOtherResponseIsPending() {
        Long program = program(1, 1), match = pair(program);

        matchCommand(program, mentor, "ACCEPT_MATCH", match);

        assertThat(matchCommand(program, mentor, "DECLINE_MATCH", match).toStatusCode())
                .isEqualTo("DECLINED");
        assertThatThrownBy(() -> matchCommand(program, mentee, "ACCEPT_MATCH", match))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void inactiveOtherPartyBlocksAcceptance_butDeclineAndOperatorWithdrawalRemainAvailable() {
        Long program = program(1, 1), match = pair(program);

        status(menteeId, "DORMANT");

        assertThat(detail(program, mentor, false).matches().getFirst().allowedActions())
                .containsExactly("DECLINE_MATCH");
        assertThatThrownBy(() -> matchCommand(program, mentor, "ACCEPT_MATCH", match))
                .isInstanceOf(SemoException.ConflictException.class);

        matchCommand(program, mentor, "DECLINE_MATCH", match);

        Long enrollment = matches.findById(match).orElseThrow().getMenteeEnrollmentId();

        withdraw(program, owner, enrollment);

        assertThat(enrollments.findById(enrollment).orElseThrow().getStatusCode())
                .isEqualTo("WITHDRAWN");
        assertThatThrownBy(() -> detail(program, mentee, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void activeRelationshipCanEndEvenWhenCounterpartyLeaves_withoutRequiringReactivation() {
        Long program = program(1, 1), match = pair(program);

        activate(program, match);
        status(menteeId, "LEFT");

        assertThat(detail(program, mentor, false).matches().getFirst().allowedActions())
                .containsExactly("END_MATCH");
        assertThat(matchCommand(program, mentor, "END_MATCH", match).toStatusCode())
                .isEqualTo("ENDED");
        assertThat(enrollments.countWaiting(clubId, null)).isEqualTo(1);
        assertThat(matches.countActive(clubId, mentorId)).isZero();
    }

    @Test
    void candidateSelectionFiltersInactiveWithdrawnAndFullyReservedEnrollments() {
        Long program = program(3, 2);
        Long a = enroll(program, mentor, "MENTOR"),
                b = enroll(program, mentee, "MENTEE"),
                c = enroll(program, other, "MENTEE");

        propose(program, a, b);

        Selection candidates = service.getCandidates(clubId, program, owner, 0, 0);

        assertThat(candidates.mentors())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.id()).isEqualTo(a);
                            assertThat(row.liveMatchCount()).isEqualTo(1);
                            assertThat(row.availableSlots()).isEqualTo(1);
                        });
        assertThat(candidates.mentees()).extracting(Enrollment::id).containsExactly(c);

        status(otherId, "DORMANT");

        assertThat(service.getCandidates(clubId, program, owner, 0, 0).mentees()).isEmpty();
        assertThat(detail(program, owner, true).enrollments())
                .filteredOn(row -> row.id().equals(c))
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.memberActive()).isFalse();
                            assertThat(row.availableSlots()).isZero();
                            assertThat(row.allowedActions()).contains("WITHDRAW");
                        });
        assertThatThrownBy(() -> propose(program, a, c))
                .isInstanceOf(SemoException.ConflictException.class);

        status(otherId, "ACTIVE");
        withdraw(program, other, c);

        assertThat(service.getCandidates(clubId, program, owner, 0, 0).mentees()).isEmpty();
    }

    @Test
    void formerOperatorCannotReadOtherPartiesPrivateEventsOrReplayOperationalCommands() {
        Long program = program(1, 1);
        Long a = enroll(program, mentor, "MENTOR"), b = enroll(program, mentee, "MENTEE");
        Long permission = grant(otherId, ClubCapability.MENTORING_MANAGE);
        EventRequest proposal = proposalBody(program, a, b);
        Event original = run(program, other, proposal);

        grants.deleteById(permission);

        assertThat(detail(program, other, false).events())
                .extracting(Event::actionCode)
                .containsExactly("CREATE");
        assertThat(detail(program, other, false).matches()).isEmpty();
        assertThatThrownBy(() -> run(program, other, proposal))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.command(clubId, program, other, proposal, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(detail(program, mentor, false).events())
                .anyMatch(row -> row.id().equals(original.id()));
    }

    @Test
    void ownParticipantReplaySurvivesOperationalRoleRevocation_onUserAliasOnly() {
        Long program = program(1, 1), match = pair(program);
        Long permission = grant(mentorId, ClubCapability.MENTORING_VIEW);
        EventRequest accept = matchBody(program, "ACCEPT_MATCH", match);
        Event original = service.command(clubId, program, mentor, accept, true);

        grants.deleteById(permission);

        assertThat(run(program, mentor, accept)).isEqualTo(original);
        assertThatThrownBy(() -> service.command(clubId, program, mentor, accept, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void exactConcurrentEnrollmentReplayCreatesOneRegistrationAndOriginalImmutableEvent()
            throws Exception {
        Long program = program(1, 1);
        EventRequest enroll = body(program, "ENROLL_MENTOR", null, null, null, null, "신청");

        assertThat(
                        concurrently(
                                () -> run(program, mentor, enroll),
                                () -> run(program, mentor, enroll)))
                .containsExactly("OK", "OK");

        Event original = run(program, mentor, enroll);

        withdraw(program, mentor, original.enrollmentId());

        assertThat(run(program, mentor, enroll)).isEqualTo(original);
        assertThat(enrollments.findAll()).hasSize(1);
        assertThat(version(program)).isEqualTo(2);
        assertThat(events.countByMentoringProgramId(program)).isEqualTo(3);
    }

    @Test
    void UUIDRejectsDifferentActorBodyOrProgram_andIndependentClubCanReuseIt() {
        Long program = program(1, 1);
        EventRequest enrollment = body(program, "ENROLL_MENTOR", null, null, null, null, "등록");

        run(program, mentor, enrollment);

        assertThatThrownBy(() -> run(program, mentee, enrollment))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                run(
                                        program,
                                        mentor,
                                        new EventRequest(
                                                enrollment.operationKey(),
                                                "ENROLL_MENTOR",
                                                enrollment.expectedVersion(),
                                                null,
                                                null,
                                                null,
                                                null,
                                                "변경된 등록")))
                .isInstanceOf(SemoException.ConflictException.class);

        Long next = program(1, 1);

        assertThatThrownBy(() -> run(next, mentor, enrollment))
                .isInstanceOf(SemoException.ConflictException.class);

        Long foreign = service.saveProgram(otherClubId, null, owner, metadata(1, 1, null)).id();

        assertThat(service.command(otherClubId, foreign, owner, enrollment, false).toStatusCode())
                .isEqualTo("ENROLLED");
    }

    @Test
    void operationPersistenceFailureRollsBackSecondAcceptanceVersionEventsAndActiveCount() {
        Long program = program(1, 1), match = pair(program);

        matchCommand(program, mentor, "ACCEPT_MATCH", match);

        int version = version(program);
        long eventCount = events.countByMentoringProgramId(program);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(MentoringOperation.class));

        assertThatThrownBy(() -> matchCommand(program, mentee, "ACCEPT_MATCH", match))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        MentoringMatch row = matches.findById(match).orElseThrow();

        assertThat(row.getStatusCode()).isEqualTo("PROPOSED");
        assertThat(row.isMentorAccepted()).isTrue();
        assertThat(row.isMenteeAccepted()).isFalse();
        assertThat(version(program)).isEqualTo(version);
        assertThat(events.countByMentoringProgramId(program)).isEqualTo(eventCount);
        assertThat(matches.countActive(clubId, null)).isZero();
    }

    @Test
    void closeProgramRejectsLiveRelationships_thenWithdrawsThirtyOneEnrollmentsAtomically() {
        Long program = program(2, 1), match = pair(program);

        assertThatThrownBy(() -> close(program))
                .isInstanceOf(SemoException.ConflictException.class);

        matchCommand(program, mentor, "DECLINE_MATCH", match);

        for (int i = 0; i < 29; i++) {
            Long person = addMember("mentoring-bulk-" + key());

            enrollments.save(
                    MentoringEnrollment.builder()
                            .clubId(clubId)
                            .mentoringProgramId(program)
                            .clubProfileId(person)
                            .memberName("참여 회원")
                            .roleCode("MENTEE")
                            .note("각자 비공개 목표")
                            .statusCode("ENROLLED")
                            .build());
        }

        EventRequest close = body(program, "CLOSE_PROGRAM", null, null, null, null, "운영 종료 근거");
        Event original = run(program, owner, close);

        assertThat(enrollments.findAll())
                .hasSize(31)
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("WITHDRAWN"));
        assertThat(events.findAll())
                .filteredOn(row -> row.getActionCode().equals("WITHDRAW"))
                .hasSize(31);
        assertThat(run(program, owner, close)).isEqualTo(original);
        assertThat(programs.findById(program).orElseThrow().getStatusCode()).isEqualTo("CLOSED");
        assertThat(detail(program, other, false).events())
                .allSatisfy(row -> assertThat(row.note()).isEmpty());
        assertThat(detail(program, mentor, false).events())
                .anyMatch(
                        row ->
                                row.actionCode().equals("WITHDRAW")
                                        && row.note().equals(close.note()));
    }

    @Test
    void bulkCloseFailureRollsBackEveryWithdrawalAndProgramState() {
        Long program = program(1, 1);

        enroll(program, mentor, "MENTOR");
        enroll(program, mentee, "MENTEE");

        int version = version(program);
        long eventCount = events.countByMentoringProgramId(program);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(MentoringOperation.class));

        assertThatThrownBy(() -> close(program))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(enrollments.findAll())
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("ENROLLED"));
        assertThat(programs.findById(program).orElseThrow().getStatusCode()).isEqualTo("OPEN");
        assertThat(version(program)).isEqualTo(version);
        assertThat(events.countByMentoringProgramId(program)).isEqualTo(eventCount);
    }

    @Test
    void metadataRequiresCurrentVersion_andStopsAfterWithdrawnEnrollmentHistory() {
        Long program = program(2, 1);

        service.saveProgram(clubId, program, owner, metadata(3, 2, 0));

        assertThatThrownBy(() -> service.saveProgram(clubId, program, owner, metadata(4, 2, 0)))
                .isInstanceOf(SemoException.ConflictException.class);

        Long enrollment = enroll(program, mentor, "MENTOR");

        withdraw(program, mentor, enrollment);

        assertThatThrownBy(
                        () ->
                                service.saveProgram(
                                        clubId, program, owner, metadata(4, 2, version(program))))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(program, owner, true).program().allowedActions())
                .doesNotContain("UPDATE");
    }

    @Test
    void wrongEnrollmentRolesAndSamePersonPairCannotBeProposed() {
        Long program = program(3, 1);
        Long a = enroll(program, mentor, "MENTOR"), b = enroll(program, mentee, "MENTEE");

        assertThatThrownBy(() -> propose(program, b, a))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThatThrownBy(() -> propose(program, a, a))
                .isInstanceOf(SemoException.ValidationException.class);

        withdraw(program, mentor, a);

        Long changed = enroll(program, mentor, "MENTEE");

        assertThatThrownBy(() -> propose(program, a, changed))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThat(matches.findAll()).isEmpty();
    }

    @Test
    void resourceTargetsCannotCrossProgramOrClubBoundaries() {
        Long program = program(2, 1), match = pair(program), another = program(2, 1);
        Long enrollment = matches.findById(match).orElseThrow().getMentorEnrollmentId();

        assertThatThrownBy(() -> withdraw(another, owner, enrollment))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> matchCommand(another, owner, "CANCEL_MATCH", match))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () -> service.getDetail(otherClubId, program, owner, true, 0, 0, 0, null))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getCandidates(otherClubId, program, owner, 0, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.saveProgram(
                                        otherClubId,
                                        program,
                                        owner,
                                        metadata(2, 1, version(program))))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void featureOffBlocksReadWriteCandidatesAndExactReplay_whilePreservingPrivateHistory() {
        Long program = program(1, 1), match = pair(program);
        EventRequest accept = matchBody(program, "ACCEPT_MATCH", match);

        run(program, mentor, accept);
        enable(clubId, false);

        assertThatThrownBy(() -> home(mentor, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> detail(program, owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.getCandidates(clubId, program, owner, 0, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> program(1, 1))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> run(program, mentor, accept))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(detail(program, mentor, false).matches())
                .singleElement()
                .satisfies(row -> assertThat(row.mentorAccepted()).isTrue());
    }

    @Test
    void waitingResponseAndActiveCountsHaveDistinctPersonalAndOperationalScopes() {
        Long program = program(3, 2);
        Long a = enroll(program, mentor, "MENTOR"),
                b = enroll(program, mentee, "MENTEE"),
                c = enroll(program, other, "MENTEE");

        assertThat(home(mentor, false).pendingCount()).isEqualTo(1);
        assertThat(adminHome().waitingCount()).isEqualTo(3);

        Long match = propose(program, a, b);

        assertThat(adminHome().waitingCount()).isEqualTo(1);
        assertThat(home(mentor, false).pendingCount()).isEqualTo(1);

        matchCommand(program, mentor, "ACCEPT_MATCH", match);

        assertThat(home(mentor, false).pendingCount()).isZero();
        assertThat(home(mentee, false).pendingCount()).isEqualTo(1);

        matchCommand(program, mentee, "ACCEPT_MATCH", match);

        assertThat(home(mentor, false).pendingCount()).isEqualTo(1);
        assertThat(home(mentee, false).pendingCount()).isEqualTo(1);
        assertThat(adminHome().pendingCount()).isEqualTo(1);
        assertThat(enrollments.countWaiting(clubId, mentorId)).isZero();
        assertThat(
                        service.getCandidates(clubId, program, owner, 0, 0)
                                .mentors()
                                .getFirst()
                                .availableSlots())
                .isEqualTo(1);
        assertThat(enrollments.findById(c).orElseThrow().getStatusCode()).isEqualTo("ENROLLED");
    }

    @Test
    void myOnlyIncludesHistoricalParticipation_butNotProgramCreationAndOperationalActions() {
        Long program = program(1, 1), match = pair(program);

        matchCommand(program, owner, "CANCEL_MATCH", match);

        assertThat(home(owner, true).programs()).isEmpty();
        assertThat(home(mentor, true).programs()).extracting(Program::id).containsExactly(program);
        assertThat(home(mentee, true).programs()).extracting(Program::id).containsExactly(program);
    }

    @Test
    void homeSummaryQueriesRemainBoundedAsListGrowsFromOneToThirtyPrograms() {
        program(1, 1);

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);

        try {
            statistics.clear();
            adminHome();

            long small = statistics.getPrepareStatementCount();

            for (int i = 0; i < 29; i++) {
                programs.save(
                        MentoringProgram.builder()
                                .clubId(clubId)
                                .title("프로그램 " + i)
                                .description("함께 배우기")
                                .pairCapacity(1)
                                .mentorCapacity(1)
                                .statusCode("OPEN")
                                .build());
            }

            statistics.clear();

            Home home = adminHome();
            long large = statistics.getPrepareStatementCount();

            assertThat(home.programs()).hasSize(30);
            assertThat(large).isLessThanOrEqualTo(small + 2);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void enrollmentAndCandidatePagesRemainBounded_andSelectedMatchBypassesMatchPage() {
        Long program = program(100, 10), match = pair(program);

        for (int i = 0; i < 31; i++) {
            Long person = addMember("mentoring-paged-" + key());

            enrollments.save(
                    MentoringEnrollment.builder()
                            .clubId(clubId)
                            .mentoringProgramId(program)
                            .clubProfileId(person)
                            .memberName("멘티 " + i)
                            .roleCode("MENTEE")
                            .note("비공개 목표")
                            .statusCode("ENROLLED")
                            .build());
        }

        Detail first = detail(program, owner, true);

        assertThat(first.enrollments()).hasSize(30);
        assertThat(first.hasMoreEnrollments()).isTrue();

        Selection candidates = service.getCandidates(clubId, program, owner, 0, 0);

        assertThat(candidates.mentees()).hasSize(30);
        assertThat(candidates.hasMoreMentees()).isTrue();
        assertThat(service.getCandidates(clubId, program, owner, 0, 1).mentees()).hasSize(1);
        assertThat(service.getDetail(clubId, program, mentor, false, 0, 99, 0, match).matches())
                .extracting(Match::id)
                .containsExactly(match);
    }

    @Test
    void immutableMatchHistoryRemainsWithOriginalPeopleAfterWithdrawAndRoleChange() {
        Long program = program(2, 1), first = pair(program);

        matchCommand(program, mentor, "DECLINE_MATCH", first);

        Long oldMentor = matches.findById(first).orElseThrow().getMentorEnrollmentId();

        withdraw(program, mentor, oldMentor);

        Long nextMentor = enroll(program, other, "MENTOR");
        Long menteeEnrollment = matches.findById(first).orElseThrow().getMenteeEnrollmentId();
        Long next = propose(program, nextMentor, menteeEnrollment);

        enroll(program, mentor, "MENTEE");

        assertThat(detail(program, mentor, false).matches())
                .extracting(Match::id)
                .containsExactly(first);
        assertThat(detail(program, mentor, false).events())
                .noneMatch(row -> next.equals(row.matchId()));
        assertThat(detail(program, other, false).matches())
                .extracting(Match::id)
                .containsExactly(next);
        assertThat(detail(program, mentee, false).matches())
                .extracting(Match::id)
                .containsExactly(next, first);
    }

    @Test
    void invalidMetadataAndExtraneousTargetsFailWithoutChangingVersion() {
        for (ProgramRequest bad :
                List.of(
                        metadata(0, 1, null),
                        metadata(101, 1, null),
                        metadata(1, 2, null),
                        metadata(20, 11, null),
                        new ProgramRequest(" ", "내용", 1, 1, null))) {
            assertThatThrownBy(() -> service.saveProgram(clubId, null, owner, bad))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        Long program = program(1, 1);

        for (EventRequest bad :
                List.of(
                        body(program, "ENROLL_MENTOR", 1L, null, null, null, "내용"),
                        body(program, "WITHDRAW", null, null, null, null, "내용"),
                        body(program, "PROPOSE_MATCH", null, 1L, null, null, "내용"),
                        body(program, "ACCEPT_MATCH", 1L, null, null, 1L, "내용"),
                        new EventRequest(
                                key(), "ENROLL_MENTOR", null, null, null, null, null, "내용"),
                        new EventRequest(
                                "invalid", "ENROLL_MENTOR", 0, null, null, null, null, "내용"),
                        body(program, "ENROLL_MENTOR", null, null, null, null, " "))) {
            assertThatThrownBy(() -> run(program, mentor, bad))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThat(version(program)).isZero();
    }

    private LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Seoul"));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul")).truncatedTo(ChronoUnit.SECONDS);
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private ProgramRequest metadata(int capacity, int mentorCapacity, Integer version) {
        return new ProgramRequest(
                "함께 배우는 멘토링", "경험과 학습을 나누는 프로그램", capacity, mentorCapacity, version);
    }

    private Long program(int capacity, int mentorCapacity) {
        return service.saveProgram(clubId, null, owner, metadata(capacity, mentorCapacity, null))
                .id();
    }

    private int version(Long program) {
        return programs.findById(program).orElseThrow().getVersion();
    }

    private EventRequest body(
            Long program,
            String action,
            Long enrollment,
            Long mentorEnrollment,
            Long menteeEnrollment,
            Long match,
            String note) {
        return new EventRequest(
                key(),
                action,
                version(program),
                enrollment,
                mentorEnrollment,
                menteeEnrollment,
                match,
                note);
    }

    private Event run(Long program, String actor, EventRequest body) {
        return service.command(clubId, program, actor, body, false);
    }

    private EventRequest proposalBody(Long program, Long mentorEnrollment, Long menteeEnrollment) {
        return body(
                program,
                "PROPOSE_MATCH",
                null,
                mentorEnrollment,
                menteeEnrollment,
                null,
                "양쪽에게 공개한 학습 목표");
    }

    private EventRequest matchBody(Long program, String action, Long match) {
        return body(program, action, null, null, null, match, "관계 처리 근거");
    }

    private Long enroll(Long program, String actor, String role) {
        return run(
                        program,
                        actor,
                        body(
                                program,
                                "ENROLL_" + role,
                                null,
                                null,
                                null,
                                null,
                                role + " 비공개 신청 사유"))
                .enrollmentId();
    }

    private Long propose(Long program, Long mentorEnrollment, Long menteeEnrollment) {
        return run(program, owner, proposalBody(program, mentorEnrollment, menteeEnrollment))
                .matchId();
    }

    private Event matchCommand(Long program, String actor, String action, Long match) {
        return run(program, actor, matchBody(program, action, match));
    }

    private void withdraw(Long program, String actor, Long enrollment) {
        run(program, actor, body(program, "WITHDRAW", enrollment, null, null, null, "참여 등록 철회"));
    }

    private void close(Long program) {
        run(program, owner, body(program, "CLOSE_PROGRAM", null, null, null, null, "프로그램 종료"));
    }

    private Long pair(Long program) {
        return propose(
                program, enroll(program, mentor, "MENTOR"), enroll(program, mentee, "MENTEE"));
    }

    private void activate(Long program, Long match) {
        matchCommand(program, mentor, "ACCEPT_MATCH", match);
        matchCommand(program, mentee, "ACCEPT_MATCH", match);
    }

    private Detail detail(Long program, String actor, boolean admin) {
        return service.getDetail(clubId, program, actor, admin, 0, 0, 0, null);
    }

    private Home home(String actor, boolean myOnly) {
        return service.getHome(clubId, actor, false, 0, "", "ALL", myOnly, null);
    }

    private Home adminHome() {
        return service.getHome(clubId, owner, true, 0, "", "ALL", false, null);
    }

    private void due(Long matchId, LocalDate dueDate) {
        MentoringMatch row = matches.findById(matchId).orElseThrow();

        ReflectionTestUtils.setField(row, "responseDueDate", dueDate);
        matches.save(row);
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id,
                owner,
                new UpdateClubFeaturesRequest(enabled ? List.of("MENTORING") : List.of()));
    }

    private Long addMember(String user) {
        Long profileId = users.resolveProfileId(user, user);
        ClubMember member =
                members.save(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(profileId)
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(now())
                                .build());

        return profiles.save(
                        ClubProfile.builder()
                                .clubMemberId(member.getClubMemberId())
                                .displayName(
                                        user.equals(other)
                                                ? "다른 회원"
                                                : user.equals(mentor) ? "멘토 회원" : "멘티 회원")
                                .build())
                .getClubProfileId();
    }

    private void status(Long id, String status) {
        ClubMember row =
                members.findById(profiles.findById(id).orElseThrow().getClubMemberId())
                        .orElseThrow();

        row.updateMembershipStatus(status);
        members.save(row);
    }

    private Long grant(Long profileId, ClubCapability capability) {
        Long position =
                positions
                        .save(
                                ClubPosition.builder()
                                        .clubId(clubId)
                                        .positionCode(key())
                                        .displayName("멘토링 담당자")
                                        .active(true)
                                        .build())
                        .getClubPositionId();
        Long permission =
                grants.save(
                                ClubPositionPermission.builder()
                                        .clubPositionId(position)
                                        .permissionKey(capability.permissionKey())
                                        .build())
                        .getClubPositionPermissionId();

        positionsAssigned.save(
                ClubMemberPosition.builder()
                        .clubMemberId(profiles.findById(profileId).orElseThrow().getClubMemberId())
                        .clubPositionId(position)
                        .assignedAt(now())
                        .build());

        return permission;
    }

    private List<String> concurrently(Supplier<?> first, Supplier<?> second) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            java.util.function.Function<Supplier<?>, Callable<String>> task =
                    action ->
                            () -> {
                                ready.countDown();

                                if (!start.await(5, TimeUnit.SECONDS)) {
                                    throw new IllegalStateException("준비 시간 초과");
                                }

                                try {
                                    action.get();

                                    return "OK";
                                } catch (SemoException.ConflictException expected) {
                                    return "CONFLICT";
                                } catch (SemoException.ResourceNotFoundException expected) {
                                    return "NOT_FOUND";
                                }
                            };
            Future<String> one = executor.submit(task.apply(first));
            Future<String> two = executor.submit(task.apply(second));

            if (!ready.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("준비 시간 초과");
            }

            start.countDown();

            return List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS));
        }
    }
}
