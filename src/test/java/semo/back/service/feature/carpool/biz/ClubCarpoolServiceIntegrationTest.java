package semo.back.service.feature.carpool.biz;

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
import semo.back.service.feature.carpool.vo.CarpoolContracts.*;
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
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_carpool_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_carpool_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubCarpoolServiceIntegrationTest {
    private static final String PRIVATE_MEETING = "비공개정확집결지-차량번호-연락안내";

    @Autowired ClubCarpoolService service;
    @Autowired CarpoolRideRepository rides;
    @Autowired CarpoolRequestRepository requests;
    @Autowired CarpoolEventRepository events;
    @MockitoSpyBean CarpoolOperationRepository operations;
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
    private String driver;
    private String rider;
    private String other;
    private Long driverId;
    private Long riderId;
    private Long otherId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalog);
        owner = "carpool-owner-" + key();
        driver = "carpool-driver-" + key();
        rider = "carpool-rider-" + key();
        other = "carpool-other-" + key();
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "카풀 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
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
        driverId = addMember(driver);
        riderId = addMember(rider);
        otherId = addMember(other);
    }

    @AfterEach
    void clearRecords() {
        reset(operations);
        operations.deleteAll();
        events.deleteAll();
        requests.deleteAll();
        rides.deleteAll();
    }

    @Test
    void history_usageModeIsPersistedAndDoesNotFollowLaterRequestMode() {
        var request = new org.springframework.mock.web.MockHttpServletRequest();

        request.setAttribute(
                semo.back.service.feature.activity.biz.ClubUsageContext.ATTRIBUTE, "ADMIN");
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));

        try {
            Long ride = ride(driver, 2);

            request.setAttribute(
                    semo.back.service.feature.activity.biz.ClubUsageContext.ATTRIBUTE, "USER");

            assertThat(detail(ride, driver, false).events())
                    .extracting(Event::actorMode)
                    .containsExactly("ADMIN");
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void memberDriverCreatesOwnRide_andOwnerCannotEditApproveOrCompleteOnTheirBehalf() {
        Long ride = ride(driver, 2);
        Long request = apply(ride, rider);

        assertThat(rides.findById(ride).orElseThrow().getDriverClubProfileId()).isEqualTo(driverId);
        assertThatThrownBy(() -> command(ride, owner, "APPROVE", request))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () ->
                                service.saveRide(
                                        clubId,
                                        ride,
                                        owner,
                                        metadata(
                                                tomorrow(),
                                                tomorrow().plusHours(2),
                                                2,
                                                version(ride))))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> command(ride, owner, "COMPLETE_RIDE", null))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(command(ride, driver, "APPROVE", request).toStatusCode()).isEqualTo("APPROVED");
        assertThat(detail(ride, driver, false).requests())
                .singleElement()
                .satisfies(row -> assertThat(row.allowedActions()).contains("CANCEL_REQUEST"));
    }

    @Test
    void meetingDetails_requireDriverOrCurrentApprovedRider_evenForOwnerAndDelegatedOperators() {
        Long ride = ride(driver, 2);
        Long request = apply(ride, rider);

        grant(otherId, ClubCapability.CARPOOL_VIEW);
        grant(otherId, ClubCapability.CARPOOL_MANAGE);

        for (String denied : List.of(owner, rider, other)) {
            assertThat(detail(ride, denied, false).ride().canSeeMeetingDetails()).isFalse();
            assertThatThrownBy(() -> service.getMeeting(clubId, ride, denied, false))
                    .isInstanceOf(SemoException.ForbiddenException.class);
        }

        assertThatThrownBy(() -> service.getMeeting(clubId, ride, owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(service.getMeeting(clubId, ride, driver, false).meetingDetails())
                .isEqualTo(PRIVATE_MEETING);

        command(ride, driver, "APPROVE", request);

        assertThat(service.getMeeting(clubId, ride, rider, false).meetingDetails())
                .isEqualTo(PRIVATE_MEETING);
        assertThat(detail(ride, rider, false).ride().canSeeMeetingDetails()).isTrue();
        assertThat(detail(ride, owner, true).ride().canSeeMeetingDetails()).isFalse();
    }

    @Test
    void cancelledApprovalImmediatelyFreesSeatAndRevokesMeeting_evenWhenOldOperationsReplay() {
        Long ride = ride(driver, 1);
        Long request = approve(ride, driver, rider);
        EventRequest cancel = body(ride, "CANCEL_REQUEST", request, "개인 사정으로 동승 취소");
        Event original = run(ride, rider, cancel);

        assertThat(detail(ride, rider, false).ride().availableSeats()).isEqualTo(1);
        assertThat(detail(ride, rider, false).ride().canSeeMeetingDetails()).isFalse();
        assertThatThrownBy(() -> service.getMeeting(clubId, ride, rider, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(run(ride, rider, cancel)).isEqualTo(original);
        assertThatThrownBy(() -> service.getMeeting(clubId, ride, rider, false))
                .isInstanceOf(SemoException.ForbiddenException.class);

        Long reapplied = apply(ride, rider);

        assertThat(reapplied).isNotEqualTo(request);
        assertThat(requests.findById(request).orElseThrow().getStatusCode()).isEqualTo("CANCELLED");
    }

    @Test
    void publicResponsesSearchNotificationsAndDtoDiagnostics_neverCopyPreciseMeetingData() {
        Long ride = ride(driver, 2);

        approve(ride, driver, rider);

        assertThat(home(owner, false).toString()).doesNotContain(PRIVATE_MEETING);
        assertThat(detail(ride, owner, true).toString()).doesNotContain(PRIVATE_MEETING);
        assertThat(events.findAll())
                .allSatisfy(row -> assertThat(row.getNote()).doesNotContain(PRIVATE_MEETING));
        assertThat(notifications.findAll())
                .allSatisfy(row -> assertThat(row.getMessage()).doesNotContain(PRIVATE_MEETING));
        assertThat(
                        service.getHome(clubId, owner, true, 0, PRIVATE_MEETING, "ALL", false, null)
                                .rides())
                .isEmpty();
        assertThat(metadata(tomorrow(), tomorrow().plusHours(1), 2, null).toString())
                .doesNotContain(PRIVATE_MEETING);
        assertThat(service.getMeeting(clubId, ride, driver, false).toString())
                .doesNotContain(PRIVATE_MEETING);
        assertThat(notifications.findAll())
                .anyMatch(
                        row ->
                                row.getTargetPath()
                                        .contains("more/carpool?status=ALL&rideId=" + ride));
    }

    @Test
    void unrelatedMembersCannotEnumeratePrivateRequests_orReadOtherRidersReasons() {
        Long ride = ride(driver, 2);
        Long request = apply(ride, rider);

        assertThat(detail(ride, other, false).requests()).isEmpty();
        assertThat(detail(ride, other, false).events())
                .extracting(Event::actionCode)
                .containsExactly("CREATE");

        for (String action : List.of("APPROVE", "REJECT", "CANCEL_REQUEST")) {
            assertThatThrownBy(() -> command(ride, other, action, request))
                    .isInstanceOf(SemoException.ResourceNotFoundException.class);
        }

        grant(otherId, ClubCapability.CARPOOL_VIEW);

        assertThat(detail(ride, other, true).requests())
                .singleElement()
                .satisfies(row -> assertThat(row.id()).isEqualTo(request));
        assertThatThrownBy(() -> command(ride, other, "CANCEL_REQUEST", request))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(detail(ride, other, true).requests().getFirst().allowedActions()).isEmpty();
    }

    @Test
    void moderationCanRejectAndCancel_butDoesNotImpersonateDriverOrGainPrivateMeeting() {
        Long ride = ride(driver, 2);
        Long request = apply(ride, rider);

        grant(otherId, ClubCapability.CARPOOL_MANAGE);

        assertThat(detail(ride, other, true).requests().getFirst().allowedActions())
                .contains("REJECT", "CANCEL_REQUEST")
                .doesNotContain("APPROVE");
        assertThatThrownBy(() -> command(ride, other, "APPROVE", request))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(command(ride, other, "REJECT", request).toStatusCode()).isEqualTo("REJECTED");

        command(ride, other, "CANCEL_RIDE", null);

        assertThatThrownBy(() -> service.getMeeting(clubId, ride, other, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(service.getMeeting(clubId, ride, driver, false).meetingDetails())
                .isEqualTo(PRIVATE_MEETING);
    }

    @Test
    void requestQueuesDoNotReserveSeats_butApprovalAndNewApplicationsRespectCapacity() {
        Long ride = ride(driver, 1);
        Long first = apply(ride, rider);
        Long second = apply(ride, other);

        assertThat(detail(ride, driver, false).ride().approvedCount()).isZero();

        command(ride, driver, "APPROVE", first);

        assertThatThrownBy(() -> command(ride, driver, "APPROVE", second))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> apply(ride, owner))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> apply(ride, rider))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(ride, owner, false).ride().allowedActions()).doesNotContain("APPLY");

        command(ride, driver, "REJECT", second);

        assertThat(requests.findById(second).orElseThrow().getStatusCode()).isEqualTo("REJECTED");
    }

    @Test
    void concurrentSameRideApprovals_cannotAssignMoreThanOneSeat() throws Exception {
        Long ride = ride(driver, 1);
        Long first = apply(ride, rider);
        Long second = apply(ride, other);
        EventRequest a = body(ride, "APPROVE", first, "승인");
        EventRequest b = body(ride, "APPROVE", second, "승인");

        assertThat(concurrently(() -> run(ride, driver, a), () -> run(ride, driver, b)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(requests.countByCarpoolRideIdAndStatusCode(ride, "APPROVED")).isEqualTo(1);
    }

    @Test
    void concurrentCrossRideApprovals_sameRiderCannotCommitToOverlappingRides() throws Exception {
        Long first = ride(driver, 1);
        Long second = ride(other, 1);
        Long one = apply(first, rider);
        Long two = apply(second, rider);
        EventRequest a = body(first, "APPROVE", one, "승인");
        EventRequest b = body(second, "APPROVE", two, "승인");

        assertThat(concurrently(() -> run(first, driver, a), () -> run(second, other, b)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(requests.findAll())
                .extracting(CarpoolRequest::getStatusCode)
                .containsExactlyInAnyOrder("APPROVED", "REQUESTED");
    }

    @Test
    void concurrentDriverCreationAndRiderApproval_shareTheSameCommitmentLock() throws Exception {
        Long ride = ride(driver, 1);
        Long request = apply(ride, rider);
        EventRequest approval = body(ride, "APPROVE", request, "승인");

        assertThat(concurrently(() -> run(ride, driver, approval), () -> ride(rider, 1)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        long commitments =
                rides.countCommitmentOverlaps(
                        clubId, riderId, null, tomorrow(), tomorrow().plusHours(1));

        assertThat(commitments).isEqualTo(1);
    }

    @Test
    void driverAndPassengerCommitments_blockBothRoleDirections_andAdjacentIntervalsRemainAllowed() {
        Long first = ride(driver, 2);

        approve(first, driver, rider);

        assertThatThrownBy(() -> ride(driver, 1))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> ride(rider, 1))
                .isInstanceOf(SemoException.ConflictException.class);

        Long second = ride(other, 2);
        Long request = apply(second, driver);

        assertThatThrownBy(() -> command(second, other, "APPROVE", request))
                .isInstanceOf(SemoException.ConflictException.class);

        Long adjacent = saveRide(rider, tomorrow().plusHours(1), tomorrow().plusHours(2), 1);

        assertThat(adjacent).isNotNull();
    }

    @Test
    void approvalCancelRace_hasOneTerminalWinnerAndConsistentSeatAccess() throws Exception {
        Long ride = ride(driver, 1);
        Long request = apply(ride, rider);
        EventRequest approval = body(ride, "APPROVE", request, "승인");
        EventRequest cancel = body(ride, "CANCEL_REQUEST", request, "취소");

        assertThat(concurrently(() -> run(ride, driver, approval), () -> run(ride, rider, cancel)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        boolean approved =
                "APPROVED".equals(requests.findById(request).orElseThrow().getStatusCode());

        assertThat(detail(ride, rider, false).ride().canSeeMeetingDetails()).isEqualTo(approved);
        assertThat(detail(ride, rider, false).ride().approvedCount()).isEqualTo(approved ? 1 : 0);
    }

    @Test
    void driverCannotApplyToOwnRide_andDuplicatePendingApplicationIsRejected() {
        Long ride = ride(driver, 2);

        assertThatThrownBy(() -> apply(ride, driver))
                .isInstanceOf(SemoException.ConflictException.class);

        apply(ride, rider);

        assertThatThrownBy(() -> apply(ride, rider))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(requests.findAll()).hasSize(1);
    }

    @Test
    void exactConcurrentOperationReplay_createsOneRequestAndReturnsOriginalEventAfterApproval()
            throws Exception {
        Long ride = ride(driver, 2);
        EventRequest apply = body(ride, "APPLY", null, "동승 신청");

        assertThat(concurrently(() -> run(ride, rider, apply), () -> run(ride, rider, apply)))
                .containsExactly("OK", "OK");

        Event original = run(ride, rider, apply);

        command(ride, driver, "APPROVE", original.requestId());

        assertThat(run(ride, rider, apply)).isEqualTo(original);
        assertThat(requests.findAll()).hasSize(1);
        assertThat(version(ride)).isEqualTo(2);
        assertThat(events.countByCarpoolRideId(ride)).isEqualTo(3);
    }

    @Test
    void operationKeyConflictingActorBodyOrRide_isRejectedAndClubScopeIsIndependent() {
        Long ride = ride(driver, 2);
        EventRequest apply = body(ride, "APPLY", null, "신청");

        run(ride, rider, apply);

        assertThatThrownBy(() -> run(ride, other, apply))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                run(
                                        ride,
                                        rider,
                                        new EventRequest(
                                                apply.operationKey(),
                                                "APPLY",
                                                apply.expectedVersion(),
                                                null,
                                                "다른 내용")))
                .isInstanceOf(SemoException.ConflictException.class);

        Long second = ride(other, 2);

        assertThatThrownBy(() -> run(second, rider, apply))
                .isInstanceOf(SemoException.ConflictException.class);

        Long foreign =
                service.saveRide(
                                otherClubId,
                                null,
                                owner,
                                metadata(tomorrow(), tomorrow().plusHours(1), 1, null))
                        .id();
        EventRequest cancel =
                new EventRequest(apply.operationKey(), "CANCEL_RIDE", 0, null, "다른 모임 취소");

        assertThat(service.command(otherClubId, foreign, owner, cancel, false).toStatusCode())
                .isEqualTo("CANCELLED");
    }

    @Test
    void revokedModerationPermission_cannotReplayPreviouslySuccessfulOperationThroughEitherAlias() {
        Long ride = ride(driver, 2);

        grant(otherId, ClubCapability.CARPOOL_VIEW);

        Long grantId = grant(otherId, ClubCapability.CARPOOL_MANAGE);
        EventRequest cancel = body(ride, "CANCEL_RIDE", null, "운영 취소");

        run(ride, other, cancel);
        grants.deleteById(grantId);

        assertThatThrownBy(() -> run(ride, other, cancel))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.command(clubId, ride, other, cancel, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(detail(ride, other, true).canManage()).isFalse();
    }

    @Test
    void adminAliasRequiresOperationalView_evenWhenDriverOrApprovedPassengerCanUseUserAlias() {
        Long ride = ride(driver, 2);

        approve(ride, driver, rider);

        assertThatThrownBy(() -> detail(ride, driver, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.getMeeting(clubId, ride, rider, true))
                .isInstanceOf(SemoException.ForbiddenException.class);

        EventRequest cancel = body(ride, "CANCEL_RIDE", null, "운전자 취소");

        assertThatThrownBy(() -> service.command(clubId, ride, driver, cancel, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(run(ride, driver, cancel).toStatusCode()).isEqualTo("CANCELLED");
    }

    @Test
    void operationSaveFailure_rollsBackApprovalSeatsVersionEventAndPrivateAccess() {
        Long ride = ride(driver, 1);
        Long request = apply(ride, rider);
        int before = version(ride);
        long count = events.countByCarpoolRideId(ride);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(CarpoolOperation.class));

        assertThatThrownBy(() -> command(ride, driver, "APPROVE", request))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(requests.findById(request).orElseThrow().getStatusCode()).isEqualTo("REQUESTED");
        assertThat(version(ride)).isEqualTo(before);
        assertThat(events.countByCarpoolRideId(ride)).isEqualTo(count);
        assertThat(detail(ride, rider, false).ride().approvedCount()).isZero();
        assertThatThrownBy(() -> service.getMeeting(clubId, ride, rider, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void departedRideBlocksAllParticipationCommands_butDriverCanCancelWholeRide() {
        Long ride = ride(driver, 2);
        Long approved = approve(ride, driver, rider);
        Long pending = apply(ride, other);

        moveTime(ride, now().minusMinutes(1), now().plusHours(1));

        assertThatThrownBy(() -> apply(ride, owner))
                .isInstanceOf(SemoException.ConflictException.class);

        for (String action : List.of("APPROVE", "REJECT", "CANCEL_REQUEST")) {
            assertThatThrownBy(() -> command(ride, driver, action, pending))
                    .isInstanceOf(SemoException.ConflictException.class);
        }

        assertThatThrownBy(() -> command(ride, rider, "CANCEL_REQUEST", approved))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> command(ride, driver, "COMPLETE_RIDE", null))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(ride, driver, false).ride().allowedActions())
                .containsExactly("CANCEL_RIDE");

        command(ride, driver, "CANCEL_RIDE", null);

        assertThat(requests.findAll())
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("CANCELLED"));
        assertThatThrownBy(() -> service.getMeeting(clubId, ride, rider, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(service.getMeeting(clubId, ride, driver, false).meetingDetails())
                .isEqualTo(PRIVATE_MEETING);
    }

    @Test
    void completionClosesApprovedAndPendingDifferently_andRetainsOwnImmutableHistory() {
        Long ride = ride(driver, 2);
        Long approved = approve(ride, driver, rider);
        Long pending = apply(ride, other);

        moveTime(ride, now().minusHours(2), now().minusHours(1));

        EventRequest complete = body(ride, "COMPLETE_RIDE", null, "예정 운행 종결");
        Event original = run(ride, driver, complete);

        assertThat(requests.findById(approved).orElseThrow().getStatusCode())
                .isEqualTo("COMPLETED");
        assertThat(requests.findById(pending).orElseThrow().getStatusCode()).isEqualTo("CANCELLED");
        assertThat(detail(ride, rider, false).events())
                .anyMatch(
                        row ->
                                row.actionCode().equals("COMPLETE_REQUEST")
                                        && row.requestId().equals(approved));
        assertThat(detail(ride, rider, false).ride().canSeeMeetingDetails()).isFalse();
        assertThat(service.getMeeting(clubId, ride, driver, false).meetingDetails())
                .isEqualTo(PRIVATE_MEETING);
        assertThat(run(ride, driver, complete)).isEqualTo(original);
        assertThat(events.countByCarpoolRideId(ride)).isEqualTo(7);
        assertThatThrownBy(() -> command(ride, driver, "CANCEL_RIDE", null))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void publicClosureEventsHideReasonAndNames_whileAffectedRiderAndViewOperatorRetainThem() {
        Long ride = ride(driver, 2);

        approve(ride, driver, rider);

        EventRequest cancel = body(ride, "CANCEL_RIDE", null, "운영자와 참여자만 확인할 취소 상세 근거");

        run(ride, driver, cancel);

        Detail publicView = detail(ride, other, false);

        assertThat(publicView.events())
                .extracting(Event::actionCode)
                .containsExactly("CANCEL_RIDE", "CREATE");
        assertThat(publicView.events())
                .allSatisfy(
                        row -> {
                            assertThat(row.note()).isEmpty();
                            assertThat(row.actorName()).isEmpty();
                            assertThat(row.subjectName()).isEmpty();
                        });
        assertThat(detail(ride, rider, false).events())
                .anyMatch(
                        row ->
                                row.actionCode().equals("CANCEL_REQUEST")
                                        && row.note().equals(cancel.note()));

        grant(otherId, ClubCapability.CARPOOL_VIEW);

        assertThat(detail(ride, other, true).events())
                .anyMatch(
                        row ->
                                row.actionCode().equals("CANCEL_RIDE")
                                        && row.note().equals(cancel.note()));
        assertThat(notifications.findAll())
                .noneMatch(row -> row.getMessage().contains(cancel.note()));
    }

    @Test
    void
            cancellationClosesThirtyOneRequestsWithoutSkipping_andReplayDoesNotDuplicateClosureEvents() {
        Long ride = ride(driver, 1);

        for (int i = 0; i < 31; i++) {
            Long person = addMember("carpool-bulk-" + key());

            requests.save(
                    CarpoolRequest.builder()
                            .clubId(clubId)
                            .carpoolRideId(ride)
                            .riderClubProfileId(person)
                            .riderName("대기 회원")
                            .note("대기 신청")
                            .statusCode("REQUESTED")
                            .build());
        }

        EventRequest cancel = body(ride, "CANCEL_RIDE", null, "운행 취소");
        Event original = run(ride, driver, cancel);

        assertThat(requests.findAll())
                .hasSize(31)
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("CANCELLED"));
        assertThat(events.findAll())
                .filteredOn(row -> row.getActionCode().equals("CANCEL_REQUEST"))
                .hasSize(31);
        assertThat(run(ride, driver, cancel)).isEqualTo(original);
        assertThat(events.countByCarpoolRideId(ride)).isEqualTo(33);
    }

    @Test
    void metadataEditsRequireCurrentVersion_andStopAfterAnyRequestHistory() {
        Long ride = ride(driver, 1);

        service.saveRide(clubId, ride, driver, metadata(tomorrow(), tomorrow().plusHours(2), 2, 0));

        assertThatThrownBy(
                        () ->
                                service.saveRide(
                                        clubId,
                                        ride,
                                        driver,
                                        metadata(tomorrow(), tomorrow().plusHours(3), 2, 0)))
                .isInstanceOf(SemoException.ConflictException.class);

        Long request = apply(ride, rider);

        command(ride, rider, "CANCEL_REQUEST", request);

        assertThatThrownBy(
                        () ->
                                service.saveRide(
                                        clubId,
                                        ride,
                                        driver,
                                        metadata(
                                                tomorrow(),
                                                tomorrow().plusHours(3),
                                                2,
                                                version(ride))))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(ride, driver, false).ride().allowedActions()).doesNotContain("UPDATE");
    }

    @Test
    void inactiveDriverBlocksNewApplicationsAndApproval_andBatchAllowedActionsHideApply() {
        Long ride = ride(driver, 2);
        Long pending = apply(ride, rider);

        deactivate(driverId);

        assertThat(home(other, false).rides().getFirst().allowedActions()).doesNotContain("APPLY");
        assertThatThrownBy(() -> apply(ride, other))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> command(ride, driver, "APPROVE", pending))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getMeeting(clubId, ride, driver, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(command(ride, owner, "REJECT", pending).toStatusCode()).isEqualTo("REJECTED");
    }

    @Test
    void inactiveRiderCannotBeApproved_andLosesOwnHistoryAndMeetingAccess() {
        Long ride = ride(driver, 2);
        Long pending = apply(ride, rider);

        deactivate(riderId);

        assertThatThrownBy(() -> command(ride, driver, "APPROVE", pending))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> detail(ride, rider, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(detail(ride, driver, false).ride().approvedCount()).isZero();
    }

    @Test
    void featureOffBlocksAllReadWriteReplayAndPrivateEndpoints_withoutDeletingHistory() {
        Long ride = ride(driver, 2);
        EventRequest apply = body(ride, "APPLY", null, "신청");

        run(ride, rider, apply);
        enable(clubId, false);

        assertThatThrownBy(() -> home(rider, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> detail(ride, owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.getMeeting(clubId, ride, driver, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> ride(other, 1))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> run(ride, rider, apply))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(detail(ride, rider, false).requests()).hasSize(1);
        assertThat(service.getMeeting(clubId, ride, driver, false).meetingDetails())
                .isEqualTo(PRIVATE_MEETING);
    }

    @Test
    void foreignClubAndRideRequestIds_areRejectedWithoutMutatingRecords() {
        Long ride = ride(driver, 2);
        Long request = apply(ride, rider);
        Long second = ride(other, 2);

        assertThatThrownBy(() -> service.getDetail(otherClubId, ride, owner, true, 0, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getMeeting(otherClubId, ride, owner, true))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.saveRide(
                                        otherClubId,
                                        ride,
                                        owner,
                                        metadata(
                                                tomorrow(),
                                                tomorrow().plusHours(1),
                                                2,
                                                version(ride))))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> command(second, other, "APPROVE", request))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(requests.findById(request).orElseThrow().getStatusCode()).isEqualTo("REQUESTED");
    }

    @Test
    void myOnlyIncludesDriverAndRiderHistory_butNotModeratorActions() {
        Long ride = ride(driver, 2);
        Long request = apply(ride, rider);

        command(ride, owner, "REJECT", request);

        assertThat(home(owner, true).rides()).isEmpty();
        assertThat(home(driver, true).rides()).extracting(Ride::id).containsExactly(ride);
        assertThat(home(rider, true).rides()).extracting(Ride::id).containsExactly(ride);
    }

    @Test
    void homeAndMoreCountsRemainScopedAndTimeAware() {
        Long ride = ride(driver, 2);
        Long request = apply(ride, rider);

        assertThat(home(driver, false).pendingCount()).isEqualTo(2);
        assertThat(home(rider, false).pendingCount()).isEqualTo(1);
        assertThat(home(other, false).pendingCount()).isZero();
        assertThat(service.getHome(clubId, owner, true, 0, "", "ALL", false, null).pendingCount())
                .isEqualTo(1);

        command(ride, driver, "APPROVE", request);
        moveTime(ride, now().minusHours(2), now().minusHours(1));

        assertThat(home(driver, false).pendingCount()).isEqualTo(1);
        assertThat(home(driver, false).overdueCount()).isEqualTo(1);
        assertThat(home(rider, false).pendingCount()).isZero();
        assertThat(home(rider, false).overdueCount()).isZero();
    }

    @Test
    void homeBatchesSummaryAndDriverStatusQueries_asListGrowsFromOneToThirtyRows() {
        ride(driver, 1);

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);

        try {
            statistics.clear();
            service.getHome(clubId, owner, true, 0, "", "OPEN", false, null);

            long small = statistics.getPrepareStatementCount();

            for (int i = 0; i < 29; i++) {
                rides.save(
                        CarpoolRide.builder()
                                .clubId(clubId)
                                .driverClubProfileId(driverId)
                                .driverName("운전자")
                                .title("대량 " + i)
                                .originArea("출발")
                                .destinationArea("도착")
                                .instructions("공개 안내")
                                .meetingDetails(PRIVATE_MEETING)
                                .departsAt(tomorrow().plusHours(i + 2))
                                .arrivesAt(tomorrow().plusHours(i + 3))
                                .passengerSeats(1)
                                .statusCode("OPEN")
                                .build());
            }

            statistics.clear();

            Home home = service.getHome(clubId, owner, true, 0, "", "OPEN", false, null);
            long large = statistics.getPrepareStatementCount();

            assertThat(home.rides()).hasSize(30);
            assertThat(large).isLessThanOrEqualTo(small + 2);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void openFeedUsesNearestDeparture_andSelectedRideBypassesFiltersForNotificationLinks() {
        Long early = saveRide(driver, tomorrow(), tomorrow().plusHours(1), 1);
        Long late = saveRide(driver, tomorrow().plusHours(3), tomorrow().plusHours(4), 1);

        assertThat(service.getHome(clubId, rider, false, 0, "", "OPEN", false, null).rides())
                .extracting(Ride::id)
                .containsExactly(early, late);
        assertThat(home(rider, false).rides()).extracting(Ride::id).containsExactly(late, early);

        command(early, driver, "CANCEL_RIDE", null);

        assertThat(service.getHome(clubId, rider, false, 0, "검색어일치없음", "OPEN", true, early).rides())
                .extracting(Ride::id)
                .containsExactly(early);
    }

    @Test
    void metadataRejectsInvalidMinuteDatesDurationYearAndSeatBounds() {
        for (RideRequest bad :
                List.of(
                        metadata(now().minusHours(1), now().plusHours(1), 1, null),
                        metadata(tomorrow(), tomorrow().plusHours(25), 1, null),
                        metadata(tomorrow(), tomorrow(), 1, null),
                        metadata(tomorrow(), tomorrow().plusHours(1), 9, null),
                        metadata(tomorrow(), tomorrow().plusHours(1), 0, null),
                        withTimes("2028-02-30T10:00", "2028-03-01T10:00"),
                        withTimes("2028-01-01T10:00:00", "2028-01-01T11:00:00"),
                        withTimes("2101-01-01T10:00", "2101-01-01T11:00"),
                        withTimes("2028-01-01T10:00Z", "2028-01-01T11:00Z"))) {
            assertThatThrownBy(() -> service.saveRide(clubId, null, driver, bad))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThat(rides.findAll()).isEmpty();
    }

    @Test
    void workflowTargetsNotesVersionsAndOperationKeys_areRequiredAndExclusive() {
        Long ride = ride(driver, 2);

        for (EventRequest bad :
                List.of(
                        new EventRequest(key(), "APPLY", 0, 1L, "신청"),
                        new EventRequest(key(), "APPROVE", 0, null, "승인"),
                        new EventRequest(key(), "CANCEL_RIDE", 0, 1L, "취소"),
                        new EventRequest(key(), "APPLY", null, null, "신청"),
                        new EventRequest(key(), "APPLY", -1, null, "신청"),
                        new EventRequest(key(), "APPLY", 0, null, " "),
                        new EventRequest("invalid", "APPLY", 0, null, "신청"))) {
            assertThatThrownBy(() -> run(ride, rider, bad))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThat(version(ride)).isZero();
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

    private RideRequest metadata(
            LocalDateTime start, LocalDateTime end, int seats, Integer version) {
        DateTimeFormatter format = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm");

        return new RideRequest(
                "함께 이동",
                "서울역 인근",
                "모임 장소 인근",
                "공개 이동 안내",
                PRIVATE_MEETING,
                start.format(format),
                end.format(format),
                seats,
                version);
    }

    private RideRequest withTimes(String start, String end) {
        return new RideRequest(
                "함께 이동", "출발 지역", "도착 지역", "공개 안내", PRIVATE_MEETING, start, end, 1, null);
    }

    private Long ride(String actor, int seats) {
        return saveRide(actor, tomorrow(), tomorrow().plusHours(1), seats);
    }

    private Long saveRide(String actor, LocalDateTime start, LocalDateTime end, int seats) {
        return service.saveRide(clubId, null, actor, metadata(start, end, seats, null)).id();
    }

    private int version(Long ride) {
        return rides.findById(ride).orElseThrow().getVersion();
    }

    private EventRequest body(Long ride, String action, Long request, String note) {
        return new EventRequest(key(), action, version(ride), request, note);
    }

    private Event run(Long ride, String actor, EventRequest body) {
        return service.command(clubId, ride, actor, body, false);
    }

    private Event command(Long ride, String actor, String action, Long request) {
        return run(ride, actor, body(ride, action, request, "처리 근거"));
    }

    private Long apply(Long ride, String actor) {
        return command(ride, actor, "APPLY", null).requestId();
    }

    private Long approve(Long ride, String driver, String actor) {
        Long request = apply(ride, actor);

        command(ride, driver, "APPROVE", request);

        return request;
    }

    private Detail detail(Long ride, String actor, boolean admin) {
        return service.getDetail(clubId, ride, actor, admin, 0, 0);
    }

    private Home home(String actor, boolean myOnly) {
        return service.getHome(clubId, actor, false, 0, "", "ALL", myOnly, null);
    }

    private void moveTime(Long rideId, LocalDateTime start, LocalDateTime end) {
        CarpoolRide ride = rides.findById(rideId).orElseThrow();

        ReflectionTestUtils.setField(ride, "departsAt", start);
        ReflectionTestUtils.setField(ride, "arrivesAt", end);
        rides.save(ride);
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id, owner, new UpdateClubFeaturesRequest(enabled ? List.of("CARPOOL") : List.of()));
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
                                                : user.equals(driver) ? "운전자" : "동승 회원")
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
                                        .displayName("카풀 담당자")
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
