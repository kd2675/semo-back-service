package semo.back.service.feature.sponsorship.biz;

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
import semo.back.service.feature.sponsorship.vo.SponsorshipContracts.*;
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
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_sponsorship_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_sponsorship_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubSponsorshipServiceIntegrationTest {
    @Autowired ClubSponsorshipService service;
    @Autowired SponsorshipAgreementRepository agreements;
    @Autowired SponsorshipObligationRepository obligations;
    @Autowired SponsorshipEventRepository events;
    @MockitoSpyBean SponsorshipOperationRepository operations;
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
    private String member;
    private String other;
    private Long memberId;
    private Long otherId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalog);
        owner = "sponsor-owner-" + key();
        member = "sponsor-member-" + key();
        other = "sponsor-other-" + key();
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "후원·협력 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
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
        memberId = addMember(member);
        otherId = addMember(other);
    }

    @AfterEach
    void clearRecords() {
        reset(operations);
        operations.deleteAll();
        events.deleteAll();
        obligations.deleteAll();
        agreements.deleteAll();
    }

    @Test
    void concurrentExclusiveActivationSerializesAcrossAgreements_andDraftDoesNotReserve()
            throws Exception {
        Long first = draft(true, "EQUIPMENT"), second = draft(false, "EQUIPMENT");

        prepare(first);
        prepare(second);

        assertThat(
                        agreements.countConflicts(
                                clubId, first, "EQUIPMENT", today(), today().plusDays(10), true))
                .isZero();

        EventRequest one = body(first, "ACTIVATE", null, null, null, null),
                two = body(second, "ACTIVATE", null, null, null, null);

        assertThat(concurrently(() -> run(first, owner, one), () -> run(second, owner, two)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(agreements.findAll())
                .extracting(SponsorshipAgreement::getStatusCode)
                .containsExactlyInAnyOrder("ACTIVE", "DRAFT");
    }

    @Test
    void nonexclusiveCoexists_butEitherSideExclusiveAndInclusiveBoundaryConflicts() {
        Long first = draft(false, "OTHER"), second = draft(false, "OTHER");

        prepare(first);
        prepare(second);
        activate(first);
        activate(second);

        Long exclusive = draft(true, "OTHER");

        prepare(exclusive);

        assertThatThrownBy(() -> activate(exclusive))
                .isInstanceOf(SemoException.ConflictException.class);

        Long separate = draft(true, "MEDIA");

        prepare(separate);
        activate(separate);

        Long boundary =
                service.saveAgreement(
                                clubId,
                                null,
                                owner,
                                metadata(
                                        today().plusDays(10),
                                        today().plusDays(12),
                                        "MEDIA",
                                        false,
                                        null,
                                        null))
                        .id();

        prepare(boundary);

        assertThatThrownBy(() -> activate(boundary))
                .isInstanceOf(SemoException.ConflictException.class);

        Long adjacent =
                service.saveAgreement(
                                clubId,
                                null,
                                owner,
                                metadata(
                                        today().plusDays(11),
                                        today().plusDays(12),
                                        "MEDIA",
                                        true,
                                        null,
                                        null))
                        .id();

        prepare(adjacent);
        activate(adjacent);

        assertThat(agreements.findById(adjacent).orElseThrow().getStatusCode()).isEqualTo("ACTIVE");
    }

    @Test
    void completedDeliverablesCannotCloseEarlyOrReleaseExclusivity_untilExplicitTermination() {
        Long agreement = draft(true, "VENUE");
        List<Long> tasks = prepare(agreement);

        activate(agreement);

        for (Long task : tasks) {
            verify(agreement, task, submit(agreement, task, assigneeUser(task), "완료 증빙").id());
        }

        assertThatThrownBy(() -> parent(agreement, "CLOSE_AGREEMENT"))
                .isInstanceOf(SemoException.ConflictException.class);

        Long next = draft(false, "VENUE");

        prepare(next);

        assertThatThrownBy(() -> activate(next))
                .isInstanceOf(SemoException.ConflictException.class);

        parent(agreement, "TERMINATE_AGREEMENT");
        activate(next);

        assertThat(agreements.findById(agreement).orElseThrow().getTerminatedOn())
                .isEqualTo(today());
        assertThat(obligations.findAll())
                .filteredOn(row -> row.getSponsorshipAgreementId().equals(agreement))
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("VERIFIED"));
    }

    @Test
    void draftPeriodChangesExposeInvalidDueDatesAndInactiveAssignees_beforeActivation() {
        Long agreement = draft(false, "TRAINING");
        List<Long> tasks = prepare(agreement);

        service.saveAgreement(
                clubId,
                agreement,
                owner,
                metadata(
                        today().plusDays(2),
                        today().plusDays(8),
                        "TRAINING",
                        false,
                        null,
                        version(agreement)));

        assertThat(detail(agreement, owner, true).agreement().invalidObligationCount())
                .isEqualTo(2);
        assertThatThrownBy(() -> activate(agreement))
                .isInstanceOf(SemoException.ConflictException.class);

        for (Long task : tasks) {
            SponsorshipObligation row = obligations.findById(task).orElseThrow();

            service.saveObligation(
                    clubId,
                    agreement,
                    task,
                    owner,
                    obligationBody(
                            agreement,
                            row.getPartyCode(),
                            today().plusDays(3),
                            row.getAssigneeProfileId()));
        }

        memberStatus(memberId, "DORMANT");

        assertThat(detail(agreement, owner, true).agreement().invalidObligationCount())
                .isEqualTo(1);
        assertThatThrownBy(() -> activate(agreement))
                .isInstanceOf(SemoException.ConflictException.class);

        memberStatus(memberId, "ACTIVE");
        activate(agreement);

        assertThat(detail(agreement, owner, true).agreement().invalidObligationCount()).isZero();
    }

    @Test
    void hundredObligationLimitCountsNonCancelledRows_andCancellationRetainsHistory() {
        Long agreement = draft(false, "APPAREL");
        List<Long> tasks = prepare(agreement);

        for (int i = 0; i < 98; i++) {
            addFixture(agreement, "CLUB", memberId, "OPEN");
        }

        assertThatThrownBy(() -> add(agreement, "PARTNER", otherId))
                .isInstanceOf(SemoException.ConflictException.class);

        run(
                agreement,
                owner,
                body(agreement, "REMOVE_OBLIGATION", tasks.getFirst(), null, null, "초안 항목 취소"));

        assertThat(add(agreement, "CLUB", memberId)).isNotNull();
        assertThat(obligations.countNotCancelled(agreement)).isEqualTo(100);
        assertThatThrownBy(
                        () ->
                                service.saveObligation(
                                        clubId,
                                        agreement,
                                        tasks.getFirst(),
                                        owner,
                                        obligationBody(agreement, "CLUB", today(), memberId)))
                .isInstanceOf(SemoException.ConflictException.class);

        activate(agreement);

        assertThat(detail(agreement, owner, true).agreement().totalObligations()).isEqualTo(100);
    }

    @Test
    void draftRemainsPrivateToOperators_andActivationNotifiesOnlyCurrentAssignees() {
        Long agreement = draft(false, "TRANSPORT");

        prepare(agreement);

        assertThat(home(member, false).agreements()).isEmpty();
        assertThatThrownBy(() -> detail(agreement, member, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(notifications.findAll())
                .noneMatch(
                        row ->
                                "SPONSORSHIP_AGREEMENT".equals(row.getResourceType())
                                        && agreement.equals(row.getResourceId()));

        activate(agreement);

        assertThat(notifications.findAll())
                .filteredOn(
                        row ->
                                "SPONSORSHIP_AGREEMENT".equals(row.getResourceType())
                                        && agreement.equals(row.getResourceId()))
                .hasSize(2)
                .allSatisfy(
                        row -> {
                            assertThat(row.getTargetPath()).contains("agreementId=" + agreement);
                            assertThat(row.getMessage()).doesNotContain("비공개");
                        });
        assertThat(detail(agreement, member, false).agreement().terms()).isNull();
        assertThat(detail(agreement, owner, true).agreement().terms())
                .isEqualTo("운영자만 보는 비공개 협약 조건");
    }

    @Test
    void reassignmentRevokesOriginalAssigneeProofAndReplay_whileNewAssigneeGetsHandoverHistory() {
        Long agreement = draft(false, "EQUIPMENT");
        Long task = prepare(agreement).getFirst();

        activate(agreement);

        EventRequest submission = proofBody(agreement, task, "원담당자의 비공개 증빙");
        Event proof = run(agreement, member, submission);

        run(agreement, owner, body(agreement, "REASSIGN", task, otherId, null, "담당 인계"));

        assertThatThrownBy(() -> service.getDetail(clubId, agreement, member, false, 0, 0, task))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> run(agreement, member, submission))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(detail(agreement, member, false).events())
                .noneMatch(row -> task.equals(row.obligationId()));

        Detail handed = service.getDetail(clubId, agreement, other, false, 0, 0, task);

        assertThat(handed.obligations())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.statusCode()).isEqualTo("OPEN");
                            assertThat(row.latestSubmission().eventId()).isEqualTo(proof.id());
                        });
        assertThat(handed.events())
                .anyMatch(
                        row ->
                                row.id().equals(proof.id())
                                        && row.evidenceText().equals("원담당자의 비공개 증빙"));
        assertThatThrownBy(() -> verify(agreement, task, proof.id()))
                .isInstanceOf(SemoException.ConflictException.class);

        Event fresh = submit(agreement, task, other, "새 담당자 확인 증빙");

        assertThatThrownBy(() -> verify(agreement, task, proof.id()))
                .isInstanceOf(SemoException.ConflictException.class);
        verify(agreement, task, fresh.id());
    }

    @Test
    void
            proofAndResolutionABARejectStaleSources_andExactHistoricalReplayDoesNotChangeCurrentState() {
        Long agreement = draft(false, "APPAREL");
        Long task = prepare(agreement).getFirst();

        activate(agreement);

        Event first = submit(agreement, task, member, "첫 증빙");

        run(agreement, owner, body(agreement, "RETURN_PROOF", task, null, first.id(), "보완 필요"));

        Event second = submit(agreement, task, member, "보완 증빙");

        assertThatThrownBy(() -> verify(agreement, task, first.id()))
                .isInstanceOf(SemoException.ConflictException.class);

        Event resolution = verify(agreement, task, second.id());
        EventRequest reopen =
                body(agreement, "REOPEN_OBLIGATION", task, null, resolution.id(), "다시 확인");
        Event original = run(agreement, owner, reopen);
        Event third = submit(agreement, task, member, "재개 후 새 증빙");
        Event latest = verify(agreement, task, third.id());

        assertThatThrownBy(
                        () ->
                                run(
                                        agreement,
                                        owner,
                                        body(
                                                agreement,
                                                "REOPEN_OBLIGATION",
                                                task,
                                                null,
                                                resolution.id(),
                                                "이전 종결 재사용")))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(run(agreement, owner, reopen)).isEqualTo(original);
        assertThat(obligations.findById(task).orElseThrow().getStatusCode()).isEqualTo("VERIFIED");
        assertThat(
                        service.getDetail(clubId, agreement, member, false, 0, 0, task)
                                .obligations()
                                .getFirst()
                                .latestResolutionEventId())
                .isEqualTo(latest.id());
        assertThat(events.findById(first.id()).orElseThrow().getEvidenceText()).isEqualTo("첫 증빙");
    }

    @Test
    void concurrentExactProofRetryStoresOneImmutableProof_andOriginalResponse() throws Exception {
        Long agreement = draft(false, "OTHER");
        Long task = prepare(agreement).getFirst();

        activate(agreement);

        int before = version(agreement);
        EventRequest proof = proofBody(agreement, task, "재시도 증빙");

        assertThat(
                        concurrently(
                                () -> run(agreement, member, proof),
                                () -> run(agreement, member, proof)))
                .containsExactly("OK", "OK");

        Event original = run(agreement, member, proof);

        verify(agreement, task, original.id());
        assertThat(run(agreement, member, proof)).isEqualTo(original);
        assertThat(events.findAll())
                .filteredOn(row -> row.getActionCode().equals("SUBMIT_PROOF"))
                .hasSize(1);
        assertThat(version(agreement)).isEqualTo(before + 2);
    }

    @Test
    void reassignAndVerifyRaceHasOneWinner_andResponsibilityMatchesResult() throws Exception {
        Long agreement = draft(false, "MEDIA");
        Long task = prepare(agreement).getFirst();

        activate(agreement);

        Event proof = submit(agreement, task, member, "확인 증빙");
        EventRequest verify = body(agreement, "VERIFY_PROOF", task, null, proof.id(), null),
                reassign = body(agreement, "REASSIGN", task, otherId, null, "담당자 변경");

        assertThat(
                        concurrently(
                                () -> run(agreement, owner, verify),
                                () -> run(agreement, owner, reassign)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        SponsorshipObligation result = obligations.findById(task).orElseThrow();

        assertThat(result.getAssigneeProfileId())
                .isEqualTo("VERIFIED".equals(result.getStatusCode()) ? memberId : otherId);
    }

    @Test
    void operationFailureRollsBackReassignmentProofScopeAndAgreementVersion() {
        Long agreement = draft(false, "TRAINING");
        Long task = prepare(agreement).getFirst();

        activate(agreement);

        Event proof = submit(agreement, task, member, "보존할 증빙");
        int before = version(agreement);
        long count = events.countBySponsorshipAgreementId(agreement);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(SponsorshipOperation.class));

        assertThatThrownBy(
                        () ->
                                run(
                                        agreement,
                                        owner,
                                        body(agreement, "REASSIGN", task, otherId, null, "담당 변경")))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        Obligation row =
                service.getDetail(clubId, agreement, member, false, 0, 0, task)
                        .obligations()
                        .getFirst();

        assertThat(row.assigneeProfileId()).isEqualTo(memberId);
        assertThat(row.statusCode()).isEqualTo("SUBMITTED");
        assertThat(row.latestSubmission().eventId()).isEqualTo(proof.id());
        assertThat(version(agreement)).isEqualTo(before);
        assertThat(events.countBySponsorshipAgreementId(agreement)).isEqualTo(count);
    }

    @Test
    void terminationClosesThirtyOneUnresolvedRows_butPreservesVerifiedAndUnfulfilledFacts() {
        Long agreement = draft(true, "FOOD_BEVERAGE");
        List<Long> tasks = prepare(agreement);

        for (int i = 0; i < 31; i++) {
            addFixture(agreement, "CLUB", memberId, "OPEN");
        }

        activate(agreement);

        verify(
                agreement,
                tasks.getFirst(),
                submit(agreement, tasks.getFirst(), member, "이행 완료").id());

        run(
                agreement,
                owner,
                body(agreement, "MARK_UNFULFILLED", tasks.getLast(), null, null, "기존 미이행 종결"));

        EventRequest terminate =
                body(agreement, "TERMINATE_AGREEMENT", null, null, null, "협약 조기 종료");
        Event original = run(agreement, owner, terminate);

        assertThat(detail(agreement, owner, true).agreement().verifiedCount()).isEqualTo(1);
        assertThat(detail(agreement, owner, true).agreement().unfulfilledCount()).isEqualTo(32);
        assertThat(events.findAll())
                .filteredOn(
                        row ->
                                row.getActionCode().equals("MARK_UNFULFILLED")
                                        && row.getVersion() == original.version())
                .hasSize(31);
        assertThat(run(agreement, owner, terminate)).isEqualTo(original);
        assertThat(agreements.findById(agreement).orElseThrow().getTerminatedOn())
                .isEqualTo(today());
        assertThat(detail(agreement, member, false).agreement().terms()).isNull();
    }

    @Test
    void draftCancellationClosesThirtyOneRowsWithoutDeletingThemOrSendingPrivateLinks() {
        Long agreement = draft(false, "VENUE");

        prepare(agreement);

        for (int i = 0; i < 29; i++) {
            addFixture(agreement, "CLUB", memberId, "OPEN");
        }

        EventRequest cancel = body(agreement, "CANCEL_AGREEMENT", null, null, null, "초안 취소");
        Event original = run(agreement, owner, cancel);

        assertThat(obligations.findAll())
                .hasSize(31)
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("CANCELLED"));
        assertThat(events.findAll())
                .filteredOn(row -> row.getActionCode().equals("CANCEL_OBLIGATION"))
                .hasSize(31)
                .allSatisfy(row -> assertThat(row.getVersion()).isEqualTo(original.version()));
        assertThat(notifications.findAll())
                .noneMatch(
                        row ->
                                "SPONSORSHIP_AGREEMENT".equals(row.getResourceType())
                                        && agreement.equals(row.getResourceId()));
        assertThatThrownBy(() -> detail(agreement, member, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(run(agreement, owner, cancel)).isEqualTo(original);
    }

    @Test
    void terminationFailureRollsBackAllChildResolutionEventsAndDoesNotReleaseExclusivity() {
        Long agreement = draft(true, "TRANSPORT");

        prepare(agreement);
        activate(agreement);

        int before = version(agreement);
        long count = events.countBySponsorshipAgreementId(agreement);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(SponsorshipOperation.class));

        assertThatThrownBy(() -> parent(agreement, "TERMINATE_AGREEMENT"))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(obligations.findAll())
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("OPEN"));
        assertThat(agreements.findById(agreement).orElseThrow().getStatusCode())
                .isEqualTo("ACTIVE");
        assertThat(agreements.findById(agreement).orElseThrow().getTerminatedOn()).isNull();
        assertThat(version(agreement)).isEqualTo(before);
        assertThat(events.countBySponsorshipAgreementId(agreement)).isEqualTo(count);

        Long next = draft(false, "TRANSPORT");

        prepare(next);

        assertThatThrownBy(() -> activate(next))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void renewalCreatesEmptyDraftAndKeepsOriginalFacts_andCannotRelinkItsSource() {
        Long source = draft(true, "EQUIPMENT");
        List<Long> tasks = prepare(source);

        activate(source);

        Event proof = submit(source, tasks.getFirst(), member, "원본 증빙");

        verify(source, tasks.getFirst(), proof.id());
        assertThatThrownBy(
                        () ->
                                service.saveAgreement(
                                        clubId,
                                        null,
                                        owner,
                                        metadata(
                                                today().plusDays(10),
                                                today().plusDays(20),
                                                "EQUIPMENT",
                                                true,
                                                source,
                                                null)))
                .isInstanceOf(SemoException.ConflictException.class);

        Long renewal =
                service.saveAgreement(
                                clubId,
                                null,
                                owner,
                                metadata(
                                        today().plusDays(11),
                                        today().plusDays(20),
                                        "EQUIPMENT",
                                        true,
                                        source,
                                        null))
                        .id();
        Detail fresh = detail(renewal, owner, true);

        assertThat(fresh.agreement().statusCode()).isEqualTo("DRAFT");
        assertThat(fresh.agreement().previousAgreementId()).isEqualTo(source);
        assertThat(fresh.obligations()).isEmpty();
        assertThat(fresh.events()).extracting(Event::actionCode).containsExactly("CREATE");
        assertThatThrownBy(
                        () ->
                                service.saveAgreement(
                                        clubId,
                                        renewal,
                                        owner,
                                        metadata(
                                                today().plusDays(11),
                                                today().plusDays(20),
                                                "EQUIPMENT",
                                                true,
                                                null,
                                                0)))
                .isInstanceOf(SemoException.ValidationException.class);

        parent(source, "TERMINATE_AGREEMENT");

        Long earlyRenewal =
                service.saveAgreement(
                                clubId,
                                null,
                                owner,
                                metadata(
                                        today(),
                                        today().plusDays(3),
                                        "EQUIPMENT",
                                        true,
                                        source,
                                        null))
                        .id();

        assertThat(detail(earlyRenewal, owner, true).obligations()).isEmpty();
        assertThat(events.findById(proof.id()).orElseThrow().getEvidenceText()).isEqualTo("원본 증빙");
    }

    @Test
    void lateProofAndExplicitUnfulfilledClosureRemainDistinct_andTerminalCannotReopen() {
        Long agreement = draft(false, "OTHER");
        List<Long> tasks = prepare(agreement);

        activate(agreement);
        expired(agreement);

        assertThatThrownBy(() -> parent(agreement, "CLOSE_AGREEMENT"))
                .isInstanceOf(SemoException.ConflictException.class);

        Event verified =
                verify(
                        agreement,
                        tasks.getFirst(),
                        submit(agreement, tasks.getFirst(), member, "기한 뒤 증빙").id());

        run(
                agreement,
                owner,
                body(agreement, "MARK_UNFULFILLED", tasks.getLast(), null, null, "미이행으로 종결"));

        assertThat(agreements.countReadyToClose(clubId, today())).isEqualTo(1);

        parent(agreement, "CLOSE_AGREEMENT");

        Agreement result = detail(agreement, owner, true).agreement();

        assertThat(result.verifiedCount()).isEqualTo(1);
        assertThat(result.unfulfilledCount()).isEqualTo(1);
        assertThat(result.statusCode()).isEqualTo("CLOSED");
        assertThatThrownBy(
                        () ->
                                run(
                                        agreement,
                                        owner,
                                        body(
                                                agreement,
                                                "REOPEN_OBLIGATION",
                                                tasks.getFirst(),
                                                null,
                                                verified.id(),
                                                "재개")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void operatorCannotImpersonateAssignee_andForeignProofOrPrivateTargetRemains404() {
        Long agreement = draft(false, "MEDIA");
        List<Long> tasks = prepare(agreement);

        activate(agreement);

        assertThatThrownBy(() -> submit(agreement, tasks.getFirst(), owner, "대리 제출"))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> submit(agreement, tasks.getFirst(), other, "타인 제출"))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        Event a = submit(agreement, tasks.getFirst(), member, "증빙 A"),
                b = submit(agreement, tasks.getLast(), other, "증빙 B");

        assertThatThrownBy(() -> verify(agreement, tasks.getFirst(), b.id()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getDetail(otherClubId, agreement, owner, true, 0, 0, null))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        grant(otherId, ClubCapability.SPONSORSHIP_VIEW);

        assertThatThrownBy(
                        () ->
                                run(
                                        agreement,
                                        other,
                                        body(
                                                agreement,
                                                "VERIFY_PROOF",
                                                tasks.getFirst(),
                                                null,
                                                a.id(),
                                                null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.getAssignees(clubId, other, 0, ""))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void revokedOperatorLosesPrivateProofHistoryAndOperationalReplay_evenWithPastActorSnapshot() {
        Long agreement = draft(false, "TRAINING");
        List<Long> tasks = prepare(agreement);

        activate(agreement);

        Event proof = submit(agreement, tasks.getFirst(), member, "비공개 증빙");
        Long permission = grant(otherId, ClubCapability.SPONSORSHIP_MANAGE);
        EventRequest verify =
                body(agreement, "VERIFY_PROOF", tasks.getFirst(), null, proof.id(), null);

        run(agreement, other, verify);
        grants.deleteById(permission);

        assertThat(detail(agreement, other, false).events())
                .noneMatch(row -> tasks.getFirst().equals(row.obligationId()));
        assertThatThrownBy(() -> run(agreement, other, verify))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.command(clubId, agreement, other, verify, true))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, false);

        assertThatThrownBy(() -> detail(agreement, owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> run(agreement, other, verify))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(
                        detail(agreement, member, false)
                                .obligations()
                                .getFirst()
                                .latestSubmission()
                                .eventId())
                .isEqualTo(proof.id());
    }

    @Test
    void homeAndProofDetailQueriesStayBoundedAcrossThirtyRows() {
        Long agreement = draft(false, "FOOD_BEVERAGE");
        Long task = prepare(agreement).getFirst();

        activate(agreement);
        submit(agreement, task, member, "처음 증빙");

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);

        try {
            statistics.clear();
            adminHome();

            long smallHome = statistics.getPrepareStatementCount();

            statistics.clear();
            detail(agreement, owner, true);

            long smallDetail = statistics.getPrepareStatementCount();

            for (int i = 0; i < 29; i++) {
                agreements.save(
                        SponsorshipAgreement.builder()
                                .clubId(clubId)
                                .partnerName("협력사")
                                .title("새 협약" + i)
                                .publicSummary("요약")
                                .terms("비공개 조건")
                                .startsOn(today())
                                .endsOn(today().plusDays(10))
                                .scopeCode("OTHER")
                                .statusCode("DRAFT")
                                .build());
            }

            for (int i = 0; i < 28; i++) {
                SponsorshipObligation row = addFixture(agreement, "CLUB", memberId, "SUBMITTED");

                events.save(
                        SponsorshipEvent.builder()
                                .clubId(clubId)
                                .sponsorshipAgreementId(agreement)
                                .sponsorshipObligationId(row.getSponsorshipObligationId())
                                .actionCode("SUBMIT_PROOF")
                                .fromStatusCode("OPEN")
                                .toStatusCode("SUBMITTED")
                                .note("")
                                .evidenceText("각 제공 항목 증빙")
                                .actorClubProfileId(memberId)
                                .assigneeProfileId(memberId)
                                .actorName("담당자")
                                .assigneeName("담당자")
                                .version(version(agreement))
                                .build());
            }

            statistics.clear();

            Home home = adminHome();
            long largeHome = statistics.getPrepareStatementCount();

            statistics.clear();

            Detail detail = detail(agreement, owner, true);
            long largeDetail = statistics.getPrepareStatementCount();

            assertThat(home.agreements()).hasSize(30);
            assertThat(largeHome).isLessThanOrEqualTo(smallHome + 2);
            assertThat(detail.obligations()).hasSize(30);
            assertThat(largeDetail).isLessThanOrEqualTo(smallDetail + 3);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void proofRequiresTextAndCredentialFreeHttps_withoutFetchingExternalResources() {
        Long agreement = draft(false, "APPAREL");
        Long task = prepare(agreement).getFirst();

        activate(agreement);

        for (String url :
                List.of(
                        "http://example.test/proof",
                        "https://user:password@example.test/proof",
                        "https:///proof",
                        "javascript:alert(1)")) {
            EventRequest invalid =
                    new EventRequest(
                            key(),
                            "SUBMIT_PROOF",
                            version(agreement),
                            task,
                            null,
                            null,
                            "증빙",
                            url,
                            null);

            assertThatThrownBy(() -> run(agreement, member, invalid))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        Event valid =
                run(
                        agreement,
                        member,
                        new EventRequest(
                                key(),
                                "SUBMIT_PROOF",
                                version(agreement),
                                task,
                                null,
                                null,
                                "증빙 설명",
                                "https://example.test/proof",
                                null));

        assertThat(valid.evidenceUrl()).isEqualTo("https://example.test/proof");
        assertThatThrownBy(
                        () ->
                                run(
                                        agreement,
                                        owner,
                                        new EventRequest(
                                                key(),
                                                "VERIFY_PROOF",
                                                version(agreement),
                                                task,
                                                null,
                                                valid.id(),
                                                "추가 증빙",
                                                null,
                                                null)))
                .isInstanceOf(SemoException.ValidationException.class);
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

    private AgreementRequest metadata(
            LocalDate start,
            LocalDate end,
            String scope,
            boolean exclusive,
            Long previous,
            Integer version) {
        return new AgreementRequest(
                "협력 파트너",
                "후원 협약",
                "모임에 공개하는 협력 요약",
                "운영자만 보는 비공개 협약 조건",
                start.toString(),
                end.toString(),
                scope,
                exclusive,
                previous,
                version);
    }

    private Long draft(boolean exclusive, String scope) {
        return service.saveAgreement(
                        clubId,
                        null,
                        owner,
                        metadata(today(), today().plusDays(10), scope, exclusive, null, null))
                .id();
    }

    private int version(Long agreement) {
        return agreements.findById(agreement).orElseThrow().getVersion();
    }

    private ObligationRequest obligationBody(
            Long agreement, String party, LocalDate due, Long assignee) {
        return new ObligationRequest(
                party,
                "제공 항목",
                "담당자와 운영자가 보는 비공개 제공 조건",
                due.toString(),
                assignee,
                version(agreement));
    }

    private Long add(Long agreement, String party, Long assignee) {
        return service.saveObligation(
                        clubId,
                        agreement,
                        null,
                        owner,
                        obligationBody(
                                agreement,
                                party,
                                agreements.findById(agreement).orElseThrow().getStartsOn(),
                                assignee))
                .id();
    }

    private List<Long> prepare(Long agreement) {
        return List.of(add(agreement, "CLUB", memberId), add(agreement, "PARTNER", otherId));
    }

    private EventRequest body(
            Long agreement,
            String action,
            Long obligation,
            Long assignee,
            Long source,
            String note) {
        return new EventRequest(
                key(), action, version(agreement), obligation, assignee, source, null, null, note);
    }

    private EventRequest proofBody(Long agreement, Long obligation, String evidence) {
        return new EventRequest(
                key(),
                "SUBMIT_PROOF",
                version(agreement),
                obligation,
                null,
                null,
                evidence,
                "https://example.test/proof",
                null);
    }

    private Event run(Long agreement, String actor, EventRequest body) {
        return service.command(clubId, agreement, actor, body, false);
    }

    private Event submit(Long agreement, Long obligation, String actor, String evidence) {
        return run(agreement, actor, proofBody(agreement, obligation, evidence));
    }

    private Event verify(Long agreement, Long obligation, Long source) {
        return run(
                agreement, owner, body(agreement, "VERIFY_PROOF", obligation, null, source, null));
    }

    private void activate(Long agreement) {
        run(agreement, owner, body(agreement, "ACTIVATE", null, null, null, null));
    }

    private void parent(Long agreement, String action) {
        run(agreement, owner, body(agreement, action, null, null, null, "운영 처리 근거"));
    }

    private Detail detail(Long agreement, String actor, boolean admin) {
        return service.getDetail(clubId, agreement, actor, admin, 0, 0, null);
    }

    private Home home(String actor, boolean myOnly) {
        return service.getHome(clubId, actor, false, 0, "", "ALL", myOnly, null);
    }

    private Home adminHome() {
        return service.getHome(clubId, owner, true, 0, "", "ALL", false, null);
    }

    private String assigneeUser(Long task) {
        return obligations.findById(task).orElseThrow().getAssigneeProfileId().equals(memberId)
                ? member
                : other;
    }

    private SponsorshipObligation addFixture(
            Long agreement, String party, Long assignee, String state) {
        return obligations.save(
                SponsorshipObligation.builder()
                        .clubId(clubId)
                        .sponsorshipAgreementId(agreement)
                        .partyCode(party)
                        .title("제공 항목")
                        .description("기존 제공 조건")
                        .dueOn(today())
                        .assigneeProfileId(assignee)
                        .assigneeName("담당자")
                        .statusCode(state)
                        .build());
    }

    private void expired(Long agreementId) {
        SponsorshipAgreement row = agreements.findById(agreementId).orElseThrow();

        ReflectionTestUtils.setField(row, "startsOn", today().minusDays(10));
        ReflectionTestUtils.setField(row, "endsOn", today().minusDays(1));
        agreements.save(row);

        for (SponsorshipObligation obligation : obligations.findAll()) {
            if (!obligation.getSponsorshipAgreementId().equals(agreementId)) {
                continue;
            }

            ReflectionTestUtils.setField(obligation, "dueOn", today().minusDays(1));
            obligations.save(obligation);
        }
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id,
                owner,
                new UpdateClubFeaturesRequest(enabled ? List.of("SPONSORSHIP") : List.of()));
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
                                .displayName(user.equals(other) ? "새 담당자" : "현재 담당자")
                                .build())
                .getClubProfileId();
    }

    private void memberStatus(Long id, String status) {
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
                                        .displayName("후원 담당자")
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
