package semo.back.service.feature.duty.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.duty.vo.DutyContracts.*;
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
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_duties_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_duties_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubDutyServiceIntegrationTest {
    @Autowired ClubDutyService service;
    @Autowired DutyShiftRepository shifts;
    @Autowired DutyAssignmentRepository dutyAssignments;
    @Autowired DutyRequestRepository requests;
    @Autowired DutyEventRepository events;
    @MockitoSpyBean DutyOperationRepository operations;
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
    private String worker;
    private String other;
    private Long memberId;
    private Long workerId;
    private Long otherId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalog);
        owner = "duty-owner-" + key();
        member = "duty-member-" + key();
        worker = "duty-worker-" + key();
        other = "duty-other-" + key();
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "당번 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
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
        workerId = addMember(worker);
        otherId = addMember(other);
    }

    @AfterEach
    void clearRecords() {
        reset(operations);
        operations.deleteAll();
        events.deleteAll();
        requests.deleteAll();
        dutyAssignments.deleteAll();
        shifts.deleteAll();
    }

    @Test
    void joinReplacementApproval_transfersOnlyAfterConsentAndPreservesOriginalResponsibility() {
        Long shift = shift(1);
        Long join = apply(shift, member);
        Long original = command(shift, owner, "APPROVE", join, null).assignmentId();
        Long replacement =
                command(shift, member, "REQUEST_REPLACEMENT", null, original).requestId();

        assertThat(activeRoster(shift))
                .extracting(DutyAssignment::getClubProfileId)
                .containsExactly(memberId);

        command(shift, worker, "OFFER_REPLACEMENT", replacement, null);

        assertThat(activeRoster(shift))
                .extracting(DutyAssignment::getClubProfileId)
                .containsExactly(memberId);

        Long next = command(shift, owner, "APPROVE", replacement, null).assignmentId();

        assertThat(activeRoster(shift))
                .extracting(DutyAssignment::getDutyAssignmentId)
                .containsExactly(next);
        assertThat(dutyAssignments.findById(original).orElseThrow().getStatusCode())
                .isEqualTo("RELEASED");
        assertThat(requests.findById(replacement).orElseThrow().getStatusCode())
                .isEqualTo("APPROVED");
        assertThat(detail(shift, member, false).events())
                .anyMatch(
                        event ->
                                event.requestId() != null
                                        && event.requestId().equals(replacement)
                                        && event.actionCode().equals("APPROVE"));
        assertThat(detail(shift, member, false).events())
                .anyMatch(
                        event ->
                                original.equals(event.assignmentId())
                                        && event.actionCode().equals("RELEASE_ASSIGNMENT")
                                        && event.toStatusCode().equals("RELEASED")
                                        && event.subjectName().equals("원래 회원")
                                        && event.version() == version(shift));
    }

    @Test
    void replacementWithdrawReopensRecruitment_andFormerCandidateRetainsOnlyOwnHistory() {
        Long shift = shift(1);
        Long assignment = approveJoin(shift, member);
        Long replacement =
                command(shift, member, "REQUEST_REPLACEMENT", null, assignment).requestId();
        EventRequest offer = body(shift, "OFFER_REPLACEMENT", replacement, null, "동의의 비공개 근거");
        Event offered = service.command(clubId, shift, worker, offer);
        EventRequest withdrawal = body(shift, "WITHDRAW_OFFER", replacement, null, "자원 철회 근거");
        Event withdrawn = service.command(clubId, shift, worker, withdrawal);

        command(shift, other, "OFFER_REPLACEMENT", replacement, null);

        assertThat(service.command(clubId, shift, worker, offer)).isEqualTo(offered);
        assertThat(service.command(clubId, shift, worker, withdrawal)).isEqualTo(withdrawn);
        assertThat(detail(shift, worker, false).requests()).isEmpty();
        assertThat(detail(shift, worker, false).events())
                .extracting(Event::actionCode)
                .contains("OFFER_REPLACEMENT", "WITHDRAW_OFFER");
        assertThat(detail(shift, worker, false).events())
                .noneMatch(
                        event ->
                                event.actorName().equals("다른 회원")
                                        && event.actionCode().equals("OFFER_REPLACEMENT"));
        assertThat(home(worker, true).shifts()).extracting(Shift::id).contains(shift);
        assertThat(activeRoster(shift))
                .extracting(DutyAssignment::getClubProfileId)
                .containsExactly(memberId);
    }

    @Test
    void publicReplacementNote_doesNotExposePrivateJoinOrOfferEvents() {
        Long shift = shift(2);
        Long assignment = approveJoin(shift, member);

        apply(shift, worker);

        EventRequest body = body(shift, "REQUEST_REPLACEMENT", null, assignment, "모집 카드에 공개한 안내");
        Long replacement = service.command(clubId, shift, member, body).requestId();
        Detail publicView = detail(shift, other, false);

        assertThat(publicView.requests())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.id()).isEqualTo(replacement);
                            assertThat(row.note()).isEqualTo(body.note());
                        });
        assertThat(publicView.events()).extracting(Event::actionCode).containsExactly("CREATE");

        command(shift, other, "OFFER_REPLACEMENT", replacement, null);

        assertThat(detail(shift, worker, false).requests())
                .noneMatch(row -> row.id().equals(replacement));
    }

    @Test
    void privateRequestTargetCommands_return404InsteadOfLeakingKindOrState() {
        Long shift = shift(2);
        Long privateJoin = apply(shift, member);

        for (String action : List.of("OFFER_REPLACEMENT", "WITHDRAW_OFFER", "CANCEL_REQUEST")) {
            assertThatThrownBy(() -> command(shift, worker, action, privateJoin, null))
                    .isInstanceOf(SemoException.ResourceNotFoundException.class);
        }

        assertThat(events.countByDutyShiftId(shift)).isEqualTo(2);
    }

    @Test
    void candidateCannotCancelWholeReplacement_andHolderCannotOfferForSelf() {
        Long shift = shift(1);
        Long assignment = approveJoin(shift, member);
        Long replacement =
                command(shift, member, "REQUEST_REPLACEMENT", null, assignment).requestId();

        assertThatThrownBy(() -> command(shift, member, "OFFER_REPLACEMENT", replacement, null))
                .isInstanceOf(SemoException.ConflictException.class);

        command(shift, worker, "OFFER_REPLACEMENT", replacement, null);

        assertThatThrownBy(() -> command(shift, worker, "CANCEL_REQUEST", replacement, null))
                .isInstanceOf(SemoException.ForbiddenException.class);

        command(shift, member, "CANCEL_REQUEST", replacement, null);

        assertThat(activeRoster(shift))
                .extracting(DutyAssignment::getClubProfileId)
                .containsExactly(memberId);
    }

    @Test
    void duplicateCandidateAndReplacementRequests_areRejected() {
        Long shift = shift(2);
        Long join = apply(shift, member);

        assertThatThrownBy(() -> apply(shift, member))
                .isInstanceOf(SemoException.ConflictException.class);

        Long assignment = command(shift, owner, "APPROVE", join, null).assignmentId();

        command(shift, member, "REQUEST_REPLACEMENT", null, assignment);

        assertThatThrownBy(() -> command(shift, member, "REQUEST_REPLACEMENT", null, assignment))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> apply(shift, member))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void pendingApplicationsDoNotReserveCapacity_butApprovalAndNewApplicationsRespectFullShift() {
        Long shift = shift(1);
        Long first = apply(shift, member);
        Long second = apply(shift, worker);

        assertThat(activeRoster(shift)).isEmpty();

        command(shift, owner, "APPROVE", first, null);

        assertThatThrownBy(() -> command(shift, owner, "APPROVE", second, null))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> apply(shift, other))
                .isInstanceOf(SemoException.ConflictException.class);

        command(shift, owner, "REJECT", second, null);

        assertThat(requests.findById(second).orElseThrow().getStatusCode()).isEqualTo("REJECTED");
    }

    @Test
    void crossShiftConcurrentApprovals_sameCandidateCannotReceiveOverlappingDuties()
            throws Exception {
        Long first = shift(1);
        Long second = shift(1);
        Long one = apply(first, member);
        Long two = apply(second, member);
        EventRequest a = body(first, "APPROVE", one, null, "승인");
        EventRequest b = body(second, "APPROVE", two, null, "승인");

        assertThat(
                        concurrently(
                                () -> service.command(clubId, first, owner, a),
                                () -> service.command(clubId, second, owner, b)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(dutyAssignments.findAll()).hasSize(1);
        assertThat(requests.findAll())
                .extracting(DutyRequest::getStatusCode)
                .containsExactlyInAnyOrder("APPROVED", "REVIEW_PENDING");
    }

    @Test
    void adjacentDutyTimes_areAllowed() {
        LocalDateTime start = tomorrow();
        Long first = saveShift(start, start.plusHours(1), 1);
        Long second = saveShift(start.plusHours(1), start.plusHours(2), 1);

        approveJoin(first, member);
        approveJoin(second, member);

        assertThat(dutyAssignments.countUpcomingAssigned(clubId, memberId, now())).isEqualTo(2);
    }

    @Test
    void replacementApprovalOverlapFailure_keepsOriginalAssignment() {
        LocalDateTime start = tomorrow();
        Long first = saveShift(start, start.plusHours(2), 1);
        Long second = saveShift(start.plusHours(1), start.plusHours(3), 1);
        Long original = approveJoin(first, member);

        approveJoin(second, worker);

        Long replacement =
                command(first, member, "REQUEST_REPLACEMENT", null, original).requestId();

        command(first, worker, "OFFER_REPLACEMENT", replacement, null);

        assertThatThrownBy(() -> command(first, owner, "APPROVE", replacement, null))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(activeRoster(first))
                .extracting(DutyAssignment::getClubProfileId)
                .containsExactly(memberId);
        assertThat(requests.findById(replacement).orElseThrow().getStatusCode())
                .isEqualTo("REVIEW_PENDING");
    }

    @Test
    void operationPersistenceFailure_rollsBackTransferVersionEventAndRequest() {
        Long shift = shift(1);
        Long original = approveJoin(shift, member);
        Long replacement =
                command(shift, member, "REQUEST_REPLACEMENT", null, original).requestId();

        command(shift, worker, "OFFER_REPLACEMENT", replacement, null);

        int version = version(shift);
        long count = events.countByDutyShiftId(shift);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(DutyOperation.class));

        assertThatThrownBy(() -> command(shift, owner, "APPROVE", replacement, null))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(activeRoster(shift))
                .extracting(DutyAssignment::getDutyAssignmentId)
                .containsExactly(original);
        assertThat(requests.findById(replacement).orElseThrow().getStatusCode())
                .isEqualTo("REVIEW_PENDING");
        assertThat(version(shift)).isEqualTo(version);
        assertThat(events.countByDutyShiftId(shift)).isEqualTo(count);
    }

    @Test
    void concurrentReplacementOffers_onlyOneConsentingCandidateBecomesPrivate() throws Exception {
        Long shift = shift(1);
        Long assignment = approveJoin(shift, member);
        Long replacement =
                command(shift, member, "REQUEST_REPLACEMENT", null, assignment).requestId();
        EventRequest first = body(shift, "OFFER_REPLACEMENT", replacement, null, "첫 동의");
        EventRequest second = body(shift, "OFFER_REPLACEMENT", replacement, null, "두번째 동의");

        assertThat(
                        concurrently(
                                () -> service.command(clubId, shift, worker, first),
                                () -> service.command(clubId, shift, other, second)))
                .containsExactlyInAnyOrder("OK", "NOT_FOUND");
        assertThat(requests.findById(replacement).orElseThrow().getCandidateClubProfileId())
                .isIn(workerId, otherId);
    }

    @Test
    void exactOperationConcurrentReplay_incrementsOnceAndReturnsOriginalEvent() throws Exception {
        Long shift = shift(1);
        EventRequest body = body(shift, "APPLY", null, null, "처리 재시도");

        assertThat(
                        concurrently(
                                () -> service.command(clubId, shift, member, body),
                                () -> service.command(clubId, shift, member, body)))
                .containsExactly("OK", "OK");

        Event original = service.command(clubId, shift, member, body);

        command(shift, owner, "APPROVE", original.requestId(), null);

        assertThat(service.command(clubId, shift, member, body)).isEqualTo(original);
        assertThat(requests.findAll()).hasSize(1);
        assertThat(version(shift)).isEqualTo(2);
    }

    @Test
    void operationScope_conflictingActorBodyOrShiftFailsButOtherClubIsIndependent() {
        Long shift = shift(1);
        EventRequest body = body(shift, "APPLY", null, null, "신청");

        service.command(clubId, shift, member, body);

        assertThatThrownBy(() -> service.command(clubId, shift, worker, body))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                service.command(
                                        clubId,
                                        shift,
                                        member,
                                        new EventRequest(
                                                body.operationKey(),
                                                "APPLY",
                                                body.expectedVersion(),
                                                null,
                                                null,
                                                "다른 내용")))
                .isInstanceOf(SemoException.ConflictException.class);

        Long second = shift(1);

        assertThatThrownBy(() -> service.command(clubId, second, member, body))
                .isInstanceOf(SemoException.ConflictException.class);

        Long foreign =
                service.saveShift(
                                otherClubId,
                                null,
                                owner,
                                metadata(tomorrow(), tomorrow().plusHours(1), 1, null))
                        .id();

        assertThat(service.command(otherClubId, foreign, owner, body).toStatusCode())
                .isEqualTo("REVIEW_PENDING");
    }

    @Test
    void unassignCancelsPendingReplacement_andMembersCannotUnilaterallyLeave() {
        Long shift = shift(1);
        Long assignment = approveJoin(shift, member);
        Long replacement =
                command(shift, member, "REQUEST_REPLACEMENT", null, assignment).requestId();

        assertThatThrownBy(() -> command(shift, member, "UNASSIGN", null, assignment))
                .isInstanceOf(SemoException.ForbiddenException.class);

        command(shift, owner, "UNASSIGN", null, assignment);

        assertThat(activeRoster(shift)).isEmpty();
        assertThat(requests.findById(replacement).orElseThrow().getStatusCode())
                .isEqualTo("CANCELLED");
        assertThat(detail(shift, member, false).events())
                .extracting(Event::actionCode)
                .contains("UNASSIGN", "CANCEL_REQUEST");
    }

    @Test
    void startedShiftBlocksEveryParticipationMutation_butCanStillBeCancelled() {
        Long shift = shift(2);
        Long assignment = approveJoin(shift, member);
        Long join = apply(shift, worker);
        Long replacement =
                command(shift, member, "REQUEST_REPLACEMENT", null, assignment).requestId();

        command(shift, other, "OFFER_REPLACEMENT", replacement, null);
        moveTime(shift, now().minusMinutes(1), now().plusHours(1));

        assertThatThrownBy(() -> apply(shift, worker))
                .isInstanceOf(SemoException.ConflictException.class);

        for (String action : List.of("APPROVE", "REJECT", "CANCEL_REQUEST")) {
            assertThatThrownBy(() -> command(shift, owner, action, join, null))
                    .isInstanceOf(SemoException.ConflictException.class);
        }

        assertThatThrownBy(() -> command(shift, other, "WITHDRAW_OFFER", replacement, null))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> command(shift, other, "OFFER_REPLACEMENT", replacement, null))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> command(shift, member, "REQUEST_REPLACEMENT", null, assignment))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> command(shift, owner, "UNASSIGN", null, assignment))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> command(shift, owner, "COMPLETE_SHIFT", null, null))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(command(shift, owner, "CANCEL_SHIFT", null, null).toStatusCode())
                .isEqualTo("CANCELLED");
    }

    @Test
    void completionClosesAssignmentsAndPendingRequests_withoutClaimingAttendance() {
        Long shift = shift(2);

        approveJoin(shift, member);

        Long join = apply(shift, worker);

        moveTime(shift, now().minusHours(2), now().minusHours(1));
        command(shift, owner, "COMPLETE_SHIFT", null, null);

        assertThat(shifts.findById(shift).orElseThrow().getStatusCode()).isEqualTo("COMPLETED");
        assertThat(dutyAssignments.findAll())
                .singleElement()
                .extracting(DutyAssignment::getStatusCode)
                .isEqualTo("COMPLETED");
        assertThat(requests.findById(join).orElseThrow().getStatusCode()).isEqualTo("CANCELLED");
        assertThat(detail(shift, member, false).assignments()).isEmpty();
        assertThat(detail(shift, member, false).events())
                .extracting(Event::actionCode)
                .contains("COMPLETE_ASSIGNMENT", "COMPLETE_SHIFT");
    }

    @Test
    void publicClosureMetadata_hidesPrivateReasonsAndNamesFromUnrelatedMembers() {
        Long shift = shift(1);

        approveJoin(shift, member);

        EventRequest body = body(shift, "CANCEL_SHIFT", null, null, "운영자만 기록한 취소 상세 사유");

        service.command(clubId, shift, owner, body);

        Detail publicView = detail(shift, other, false);

        assertThat(publicView.events())
                .extracting(Event::actionCode)
                .containsExactly("CANCEL_SHIFT", "CREATE");
        assertThat(publicView.events())
                .allSatisfy(
                        event -> {
                            assertThat(event.note()).isEmpty();
                            assertThat(event.actorName()).isEmpty();
                            assertThat(event.subjectName()).isEmpty();
                        });

        grant(otherId, ClubCapability.DUTY_VIEW);

        assertThat(detail(shift, other, true).events())
                .anyMatch(event -> event.note().equals(body.note()));
        assertThat(notifications.findAll())
                .noneMatch(notification -> notification.getMessage().contains(body.note()));
    }

    @Test
    void metadataEdits_stopAfterAnyParticipationHistoryAndRejectStaleVersion() {
        Long shift = shift(1);

        service.saveShift(
                clubId, shift, owner, metadata(tomorrow(), tomorrow().plusHours(2), 2, 0));

        assertThatThrownBy(
                        () ->
                                service.saveShift(
                                        clubId,
                                        shift,
                                        owner,
                                        metadata(tomorrow(), tomorrow().plusHours(3), 2, 0)))
                .isInstanceOf(SemoException.ConflictException.class);

        Long request = apply(shift, member);

        command(shift, member, "CANCEL_REQUEST", request, null);

        assertThatThrownBy(
                        () ->
                                service.saveShift(
                                        clubId,
                                        shift,
                                        owner,
                                        metadata(
                                                tomorrow(),
                                                tomorrow().plusHours(3),
                                                2,
                                                version(shift))))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void myOnlyExcludesRegistrationAndApprovalOnlyOperators() {
        Long shift = shift(1);

        approveJoin(shift, member);

        assertThat(home(owner, true).shifts()).isEmpty();
        assertThat(home(member, true).shifts()).extracting(Shift::id).containsExactly(shift);
    }

    @Test
    void viewDelegationDoesNotAllowWrites_andRevokedManageCannotReplayOperatingCommand() {
        Long shift = shift(1);

        grant(workerId, ClubCapability.DUTY_VIEW);

        assertThat(detail(shift, worker, true).canManage()).isFalse();
        assertThatThrownBy(() -> command(shift, worker, "CANCEL_SHIFT", null, null))
                .isInstanceOf(SemoException.ForbiddenException.class);

        Long permission = grant(workerId, ClubCapability.DUTY_MANAGE);
        EventRequest cancel = body(shift, "CANCEL_SHIFT", null, null, "운영 취소");

        service.command(clubId, shift, worker, cancel);
        grants.deleteById(permission);

        assertThatThrownBy(() -> service.command(clubId, shift, worker, cancel))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(detail(shift, worker, true).canManage()).isFalse();
    }

    @Test
    void inactiveCandidateCannotBeApproved_andInactiveMemberCannotReadHistory() {
        Long shift = shift(1);
        Long request = apply(shift, member);

        deactivate(memberId);

        assertThatThrownBy(() -> command(shift, owner, "APPROVE", request, null))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> detail(shift, member, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(activeRoster(shift)).isEmpty();
    }

    @Test
    void targetOwnershipAndClubBoundaries_areCheckedForEveryResource() {
        Long first = shift(2);
        Long assignment = approveJoin(first, member);
        Long request = apply(first, worker);
        Long second = shift(2);

        assertThatThrownBy(() -> service.getDetail(otherClubId, first, owner, true, 0, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.saveShift(
                                        otherClubId,
                                        first,
                                        owner,
                                        metadata(
                                                tomorrow(),
                                                tomorrow().plusHours(1),
                                                2,
                                                version(first))))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> command(second, owner, "APPROVE", request, null))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> command(second, owner, "UNASSIGN", null, assignment))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> command(first, worker, "REQUEST_REPLACEMENT", null, assignment))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void featureOffBlocksReadsWritesAndExactReplay_whileHistoryRemains() {
        Long shift = shift(1);
        EventRequest apply = body(shift, "APPLY", null, null, "신청");

        service.command(clubId, shift, member, apply);
        enable(clubId, false);

        assertThatThrownBy(() -> home(member, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> detail(shift, owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () ->
                                service.saveShift(
                                        clubId,
                                        null,
                                        owner,
                                        metadata(tomorrow(), tomorrow().plusHours(1), 1, null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.command(clubId, shift, member, apply))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(detail(shift, member, false).requests()).hasSize(1);
    }

    @Test
    void metadataRejectsInvalidLocalTimesDatesDurationsAndCapacity() {
        for (ShiftRequest bad :
                List.of(
                        metadata(now().minusHours(1), now().plusHours(1), 1, null),
                        metadata(tomorrow(), tomorrow().plusHours(25), 1, null),
                        metadata(tomorrow(), tomorrow(), 1, null),
                        metadata(tomorrow(), tomorrow().plusHours(1), 51, null),
                        new ShiftRequest(
                                "제목", "", "내용", "2026-02-30T10:00", "2026-03-01T10:00", 1, null),
                        new ShiftRequest(
                                "제목",
                                "",
                                "내용",
                                "2028-01-01T10:00:00",
                                "2028-01-01T11:00:00",
                                1,
                                null))) {
            assertThatThrownBy(() -> service.saveShift(clubId, null, owner, bad))
                    .isInstanceOf(SemoException.ValidationException.class);
        }
    }

    @Test
    void targetFieldsAreExclusiveAndNotesAndVersionsAreRequired() {
        Long shift = shift(1);

        for (EventRequest bad :
                List.of(
                        new EventRequest(key(), "APPLY", 0, 1L, null, "신청"),
                        new EventRequest(key(), "APPROVE", 0, null, null, "승인"),
                        new EventRequest(key(), "UNASSIGN", 0, 1L, 1L, "해제"),
                        new EventRequest(key(), "APPLY", null, null, null, "신청"),
                        new EventRequest(key(), "APPLY", 0, null, null, " "))) {
            assertThatThrownBy(() -> service.command(clubId, shift, owner, bad))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThat(version(shift)).isZero();
    }

    @Test
    void homeBatchesSummaryQueries_asListGrowsFromOneToThirtyRows() {
        shift(1);

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);

        try {
            statistics.clear();
            service.getHome(clubId, owner, true, 0, "", "OPEN", false, null);

            long small = statistics.getPrepareStatementCount();

            for (int i = 0; i < 29; i++) {
                shifts.save(
                        DutyShift.builder()
                                .clubId(clubId)
                                .title("대량 " + i)
                                .location("")
                                .instructions("안내")
                                .startsAt(tomorrow())
                                .endsAt(tomorrow().plusHours(1))
                                .capacity(1)
                                .statusCode("OPEN")
                                .build());
            }

            statistics.clear();

            Home home = service.getHome(clubId, owner, true, 0, "", "OPEN", false, null);
            long large = statistics.getPrepareStatementCount();

            assertThat(home.shifts()).hasSize(30);
            assertThat(large).isLessThanOrEqualTo(small + 2);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void cancellationClosesMoreThanOnePageOfPendingRequests_withoutSkippingRows() {
        Long shift = shift(1);

        for (int i = 0; i < 31; i++) {
            Long person = addMember("duty-bulk-" + key());

            requests.save(
                    DutyRequest.builder()
                            .clubId(clubId)
                            .dutyShiftId(shift)
                            .kind("JOIN")
                            .statusCode("REVIEW_PENDING")
                            .requesterClubProfileId(person)
                            .requesterName("대기 회원")
                            .candidateClubProfileId(person)
                            .candidateName("대기 회원")
                            .note("대기 신청")
                            .build());
        }

        command(shift, owner, "CANCEL_SHIFT", null, null);

        assertThat(requests.findAll())
                .hasSize(31)
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("CANCELLED"));
        assertThat(events.findAll())
                .filteredOn(row -> row.getActionCode().equals("CANCEL_REQUEST"))
                .hasSize(31);
    }

    @Test
    void openFeedShowsNearestShiftFirst_whileAllKeepsCreationHistoryOrder() {
        Long early = saveShift(tomorrow(), tomorrow().plusHours(1), 1);
        Long late = saveShift(tomorrow().plusHours(3), tomorrow().plusHours(4), 1);

        assertThat(service.getHome(clubId, member, false, 0, "", "OPEN", false, null).shifts())
                .extracting(Shift::id)
                .containsExactly(early, late);
        assertThat(service.getHome(clubId, member, false, 0, "", "ALL", false, null).shifts())
                .extracting(Shift::id)
                .containsExactly(late, early);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul")).truncatedTo(ChronoUnit.MINUTES);
    }

    private LocalDateTime tomorrow() {
        return now().plusDays(1);
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private ShiftRequest metadata(
            LocalDateTime start, LocalDateTime end, int capacity, Integer version) {
        DateTimeFormatter format = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm");

        return new ShiftRequest(
                "문 여는 당번",
                "1층",
                "열쇠 인계 확인",
                start.format(format),
                end.format(format),
                capacity,
                version);
    }

    private Long shift(int capacity) {
        return saveShift(tomorrow(), tomorrow().plusHours(1), capacity);
    }

    private Long saveShift(LocalDateTime start, LocalDateTime end, int capacity) {
        return service.saveShift(clubId, null, owner, metadata(start, end, capacity, null)).id();
    }

    private int version(Long shift) {
        return shifts.findById(shift).orElseThrow().getVersion();
    }

    private EventRequest body(
            Long shift, String action, Long request, Long assignment, String note) {
        return new EventRequest(key(), action, version(shift), request, assignment, note);
    }

    private Event command(Long shift, String actor, String action, Long request, Long assignment) {
        return service.command(
                clubId, shift, actor, body(shift, action, request, assignment, "처리 근거"));
    }

    private Long apply(Long shift, String actor) {
        return command(shift, actor, "APPLY", null, null).requestId();
    }

    private Long approveJoin(Long shift, String actor) {
        return command(shift, owner, "APPROVE", apply(shift, actor), null).assignmentId();
    }

    private List<DutyAssignment> activeRoster(Long shift) {
        return dutyAssignments.findByDutyShiftIdAndStatusCodeOrderByDutyAssignmentIdAsc(
                shift, "ACTIVE");
    }

    private Detail detail(Long shift, String actor, boolean admin) {
        return service.getDetail(clubId, shift, actor, admin, 0, 0);
    }

    private Home home(String actor, boolean myOnly) {
        return service.getHome(clubId, actor, false, 0, "", "ALL", myOnly, null);
    }

    private void moveTime(Long shiftId, LocalDateTime start, LocalDateTime end) {
        DutyShift shift = shifts.findById(shiftId).orElseThrow();

        ReflectionTestUtils.setField(shift, "startsAt", start);
        ReflectionTestUtils.setField(shift, "endsAt", end);
        shifts.save(shift);
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id,
                owner,
                new UpdateClubFeaturesRequest(enabled ? List.of("SHIFT_DUTY") : List.of()));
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
                                                : user.equals(worker) ? "자원 회원" : "원래 회원")
                                .build())
                .getClubProfileId();
    }

    private void deactivate(Long id) {
        ClubMember row =
                members.findById(profiles.findById(id).orElseThrow().getClubMemberId())
                        .orElseThrow();

        row.updateMembershipStatus("LEFT");
        members.save(row);
    }

    private Long grant(Long profileId, ClubCapability capability) {
        Long position =
                positions
                        .save(
                                ClubPosition.builder()
                                        .clubId(clubId)
                                        .positionCode(key())
                                        .displayName("당번 담당자")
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
