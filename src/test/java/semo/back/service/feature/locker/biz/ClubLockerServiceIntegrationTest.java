package semo.back.service.feature.locker.biz;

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
import semo.back.service.feature.locker.vo.LockerContracts.*;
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
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_lockers_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_lockers_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubLockerServiceIntegrationTest {
    @Autowired ClubLockerService service;
    @Autowired LockerAllocationRepository allocations;
    @Autowired LockerEventRepository events;
    @Autowired LockerResourceRepository resources;
    @MockitoSpyBean LockerOperationRepository operations;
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
        owner = "locker-owner-" + key();
        member = "locker-member-" + key();
        other = "locker-other-" + key();
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "사물함 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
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
        allocations.deleteAll();
        resources.deleteAll();
    }

    @Test
    void requestNeedsNoResourceAndConcurrentRequestsCannotCreateTwoLiveAllocations()
            throws Exception {
        RequestRequest first = requestBody(), second = requestBody();

        assertThat(home(member, false).canRequest()).isTrue();
        assertThat(concurrently(() -> request(member, first), () -> request(member, second)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        Home home = home(member, false);

        assertThat(home.resources()).isEmpty();
        assertThat(home.allocations()).hasSize(1);
        assertThat(home.currentAllocation().statusCode()).isEqualTo("WAITING");
        assertThat(home.canRequest()).isFalse();
    }

    @Test
    void simultaneousSameUuidReturnsOneOriginalEvent_andRequestReplayAfterClosureDoesNotResurrect()
            throws Exception {
        RequestRequest body = requestBody();

        assertThat(concurrently(() -> request(member, body), () -> request(member, body)))
                .containsExactly("OK", "OK");

        Event original = request(member, body);

        assertThat(events.countByLockerAllocationId(original.allocationId())).isEqualTo(1);

        run(
                original.allocationId(),
                member,
                action(original.allocationId(), "CANCEL_REQUEST", original.id()));

        Event next = request(member, requestBody());

        assertThat(request(member, body)).isEqualTo(original);
        assertThat(home(member, false).currentAllocation().id()).isEqualTo(next.allocationId());
        assertThat(allocations.count()).isEqualTo(2);
        assertThat(events.countByLockerAllocationId(original.allocationId())).isEqualTo(2);
        assertThatThrownBy(() -> request(other, body))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () -> request(member, new RequestRequest(body.operationKey(), "바뀐 신청 사유")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void fifoUsesIdForSameMinuteAndInactiveHeadRequiresExplicitRejection() {
        Resource resource = resource();
        Event first = request(member, requestBody()), second = request(other, requestBody());

        set(first.allocationId(), "queuedAt", now());
        set(second.allocationId(), "queuedAt", now());
        memberStatus(memberId, "DORMANT");

        assertThat(detail(second.allocationId(), owner, true).allocation().queuePosition())
                .isEqualTo(2);
        assertThatThrownBy(() -> offer(second, resource))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> offer(first, resource))
                .isInstanceOf(SemoException.ConflictException.class);

        run(
                first.allocationId(),
                owner,
                action(first.allocationId(), "REJECT_REQUEST", first.id()));

        assertThat(detail(second.allocationId(), owner, true).allocation().queuePosition())
                .isEqualTo(1);
        assertThat(offer(second, resource).toStatusCode()).isEqualTo("OFFERED");
    }

    @Test
    void competingOffersAndResourceVersionAbaCannotReserveOrReassignTwice() throws Exception {
        Resource one = resource(), two = resource();
        Event waiting = request(member, requestBody());
        EventRequest a = offerBody(waiting, one), b = offerBody(waiting, two);

        assertThat(
                        concurrently(
                                () -> run(waiting.allocationId(), owner, a),
                                () -> run(waiting.allocationId(), owner, b)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        Allocation reserved = detail(waiting.allocationId(), owner, true).allocation();

        assertThat(
                        allocations.countHolding(clubId, one.id())
                                + allocations.countHolding(clubId, two.id()))
                .isEqualTo(1);

        run(
                waiting.allocationId(),
                owner,
                action(waiting.allocationId(), "CANCEL_OFFER", reserved.latestOfferEventId()));

        Event next = request(other, requestBody());
        Resource old = reserved.resourceId().equals(one.id()) ? one : two;

        assertThatThrownBy(() -> offer(next, old))
                .isInstanceOf(SemoException.ConflictException.class);

        Resource refreshed = service.getResourceDetail(clubId, old.id(), owner, 0).resource();

        assertThat(refreshed.version()).isEqualTo(2);

        offer(next, refreshed);
    }

    @Test
    void expiredOfferStillReservesAndBlocksMetadataAndNewRequestUntilExplicitExpiry() {
        Resource resource = resource();
        Event waiting = request(member, requestBody()), offered = offer(waiting, resource);

        set(waiting.allocationId(), "offerDueAt", now().minusMinutes(1));

        assertThat(home(other, false).resources().getFirst().occupancyStatus())
                .isEqualTo("RESERVED");
        assertThatThrownBy(
                        () ->
                                run(
                                        waiting.allocationId(),
                                        member,
                                        action(waiting.allocationId(), "ACCEPT", offered.id())))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                run(
                                        waiting.allocationId(),
                                        owner,
                                        action(
                                                waiting.allocationId(),
                                                "CANCEL_OFFER",
                                                offered.id())))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> request(member, requestBody()))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                service.saveResource(
                                        clubId,
                                        resource.id(),
                                        owner,
                                        new ResourceRequest("변경", "위치", "설명", "수령", false, 1)))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(waiting.allocationId(), owner, true).allocation().allowedActions())
                .containsExactly("EXPIRE_OFFER");
        assertThat(
                        run(
                                        waiting.allocationId(),
                                        owner,
                                        action(
                                                waiting.allocationId(),
                                                "EXPIRE_OFFER",
                                                offered.id()))
                                .toStatusCode())
                .isEqualTo("OFFER_EXPIRED");
        assertThat(home(member, false).canRequest()).isTrue();
        assertThat(home(other, false).resources().getFirst().occupancyStatus())
                .isEqualTo("AVAILABLE");
    }

    @Test
    void offerDeadlineMinuteIsInclusiveAndOnlyLaterMinuteMayExpire() {
        Event waiting = request(member, requestBody()), offered = offer(waiting, resource());

        set(waiting.allocationId(), "offerDueAt", now());

        assertThatThrownBy(
                        () ->
                                run(
                                        waiting.allocationId(),
                                        owner,
                                        action(
                                                waiting.allocationId(),
                                                "EXPIRE_OFFER",
                                                offered.id())))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(
                        run(
                                        waiting.allocationId(),
                                        member,
                                        action(waiting.allocationId(), "ACCEPT", offered.id()))
                                .toStatusCode())
                .isEqualTo("ASSIGNED");
    }

    @Test
    void endedAssignmentStaysOccupiedUntilReturnAndPhysicalEmptyConfirmation() {
        Event accepted = assigned(member);
        Long id = accepted.allocationId();

        set(id, "endsOn", now().toLocalDate().minusDays(1));

        assertThat(home(other, false).resources().getFirst().occupancyStatus())
                .isEqualTo("OCCUPIED");
        assertThat(home(member, false).pendingCount()).isEqualTo(1);
        assertThat(home(owner, true).overdueCount()).isEqualTo(1);

        Event returned = run(id, member, action(id, "REQUEST_RETURN", accepted.id()));

        assertThat(home(other, false).resources().getFirst().occupancyStatus())
                .isEqualTo("OCCUPIED");
        assertThat(home(member, false).pendingCount()).isZero();
        assertThat(home(owner, true).pendingCount()).isEqualTo(1);

        memberStatus(memberId, "DORMANT");

        Event empty = run(id, owner, action(id, "CONFIRM_EMPTY", returned.id()));

        assertThat(empty.toStatusCode()).isEqualTo("CLOSED");
        assertThat(empty.resourceVersion()).isEqualTo(3);
        assertThat(home(other, false).resources().getFirst().occupancyStatus())
                .isEqualTo("AVAILABLE");
    }

    @Test
    void renewalWaiterFairnessLatestSourceAndTermSnapshotsSurviveRejectionAndApproval() {
        Event accepted = assigned(member);
        Long id = accepted.allocationId();
        LocalDate originalEnd = accepted.afterEndsOn();
        Event firstRenewal = renew(id, member, accepted.id(), originalEnd.plusDays(10));
        Event waiting = request(other, requestBody());

        assertThatThrownBy(() -> run(id, owner, action(id, "APPROVE_RENEWAL", firstRenewal.id())))
                .isInstanceOf(SemoException.ConflictException.class);

        run(id, owner, action(id, "REJECT_RENEWAL", firstRenewal.id()));

        assertThat(detail(id, member, false).allocation().latestTermEventId())
                .isEqualTo(accepted.id());

        Event secondRenewal = renew(id, member, accepted.id(), originalEnd.plusDays(20));

        run(
                waiting.allocationId(),
                owner,
                action(waiting.allocationId(), "REJECT_REQUEST", waiting.id()));

        assertThatThrownBy(() -> run(id, owner, action(id, "APPROVE_RENEWAL", firstRenewal.id())))
                .isInstanceOf(SemoException.ConflictException.class);

        Event extended = run(id, owner, action(id, "APPROVE_RENEWAL", secondRenewal.id()));

        assertThat(extended.beforeEndsOn()).isEqualTo(originalEnd);
        assertThat(extended.afterEndsOn()).isEqualTo(originalEnd.plusDays(20));
        assertThat(extended.beforeRequestedEndsOn()).isEqualTo(originalEnd.plusDays(20));
        assertThat(extended.afterRequestedEndsOn()).isNull();
        assertThat(events.findById(accepted.id()).orElseThrow().getAfterEndsOn())
                .isEqualTo(originalEnd);
        assertThat(detail(id, member, false).allocation().latestTermEventId())
                .isEqualTo(extended.id());
    }

    @Test
    void returnDuringRenewalPreservesCancelledProposalAndRequiresRenewalSource() {
        Event accepted = assigned(member);
        Long id = accepted.allocationId();
        Event renewed = renew(id, member, accepted.id(), accepted.afterEndsOn().plusDays(10));

        assertThatThrownBy(() -> run(id, member, action(id, "REQUEST_RETURN", accepted.id())))
                .isInstanceOf(SemoException.ConflictException.class);

        Event returned = run(id, member, action(id, "REQUEST_RETURN", renewed.id()));

        assertThat(returned.fromStatusCode()).isEqualTo("RENEWAL_PENDING");
        assertThat(returned.beforeRequestedEndsOn()).isEqualTo(accepted.afterEndsOn().plusDays(10));
        assertThat(returned.afterRequestedEndsOn()).isNull();
        assertThat(returned.afterEndsOn()).isEqualTo(accepted.afterEndsOn());
        assertThatThrownBy(() -> run(id, owner, action(id, "CONFIRM_EMPTY", renewed.id())))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(run(id, owner, action(id, "CONFIRM_EMPTY", returned.id())).toStatusCode())
                .isEqualTo("CLOSED");
    }

    @Test
    void competingRenewalApprovalAndReturnHaveOneWinnerAndOneImmutableTransition()
            throws Exception {
        Event accepted = assigned(member);
        Long id = accepted.allocationId();
        Event renewal = renew(id, member, accepted.id(), accepted.afterEndsOn().plusDays(10));
        EventRequest approval = action(id, "APPROVE_RENEWAL", renewal.id()),
                returned = action(id, "REQUEST_RETURN", renewal.id());

        assertThat(concurrently(() -> run(id, owner, approval), () -> run(id, member, returned)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(version(id)).isEqualTo(4);
        assertThat(events.countByLockerAllocationId(id)).isEqualTo(5);
        assertThat(home(other, false).resources().getFirst().occupancyStatus())
                .isEqualTo("OCCUPIED");
    }

    @Test
    void inactiveClaimantCannotRenewButOperatorCanReturnAndClearOccupiedResource() {
        Event accepted = assigned(member);
        Long id = accepted.allocationId();
        Event renewal = renew(id, member, accepted.id(), accepted.afterEndsOn().plusDays(10));

        memberStatus(memberId, "DORMANT");

        assertThatThrownBy(() -> run(id, owner, action(id, "APPROVE_RENEWAL", renewal.id())))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> detail(id, member, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        Event returned = run(id, owner, action(id, "REQUEST_RETURN", renewal.id()));

        run(id, owner, action(id, "CONFIRM_EMPTY", returned.id()));

        assertThat(home(other, false).resources().getFirst().occupancyStatus())
                .isEqualTo("AVAILABLE");
    }

    @Test
    void lostOperatorRightsBlockPrivateReplayBeforeUuidAndViewerOnlyCannotOperate() {
        Event waiting = request(member, requestBody());
        Long permission = grant(otherId, ClubCapability.LOCKER_MANAGE);
        EventRequest reject = action(waiting.allocationId(), "REJECT_REQUEST", waiting.id());
        Event original = run(waiting.allocationId(), other, reject);

        grants.deleteById(permission);

        assertThatThrownBy(() -> run(waiting.allocationId(), other, reject))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () -> service.command(clubId, waiting.allocationId(), other, reject, true))
                .isInstanceOf(SemoException.ForbiddenException.class);

        grant(otherId, ClubCapability.LOCKER_VIEW);

        assertThat(detail(waiting.allocationId(), other, true).allocation().id())
                .isEqualTo(waiting.allocationId());
        assertThatThrownBy(() -> run(waiting.allocationId(), other, reject))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(events.findById(original.id()).orElseThrow().getToStatusCode())
                .isEqualTo("REJECTED");
    }

    @Test
    void featureOffPreservesReservationAndBlocksReadAndOriginalReplayUntilReenabled() {
        Resource resource = resource();
        Event waiting = request(member, requestBody());
        EventRequest offer = offerBody(waiting, resource);
        Event original = run(waiting.allocationId(), owner, offer);

        enable(clubId, false);

        assertThatThrownBy(() -> home(member, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> run(waiting.allocationId(), owner, offer))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(run(waiting.allocationId(), owner, offer)).isEqualTo(original);
        assertThat(home(other, false).resources().getFirst().occupancyStatus())
                .isEqualTo("RESERVED");
    }

    @Test
    void failedOfferOperationRollsBackResourceReservationAllocationVersionAndEventTogether() {
        Resource resource = resource();
        Event waiting = request(member, requestBody());
        EventRequest offer = offerBody(waiting, resource);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(LockerOperation.class));

        assertThatThrownBy(() -> run(waiting.allocationId(), owner, offer))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(version(waiting.allocationId())).isZero();
        assertThat(resources.findById(resource.id()).orElseThrow().getVersion()).isZero();
        assertThat(allocations.countHolding(clubId, resource.id())).isZero();
        assertThat(events.countByLockerAllocationId(waiting.allocationId())).isEqualTo(1);
        assertThat(run(waiting.allocationId(), owner, offer).toStatusCode()).isEqualTo("OFFERED");
    }

    @Test
    void failedEmptyConfirmationKeepsOriginalOccupancyAndSuccessfulRetryReleasesOnce() {
        Event accepted = assigned(member);
        Long id = accepted.allocationId();
        Event returned = run(id, member, action(id, "REQUEST_RETURN", accepted.id()));
        EventRequest body = action(id, "CONFIRM_EMPTY", returned.id());
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(LockerOperation.class));

        assertThatThrownBy(() -> run(id, owner, body))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(version(id)).isEqualTo(3);
        assertThat(events.countByLockerAllocationId(id)).isEqualTo(4);
        assertThat(home(other, false).resources().getFirst().occupancyStatus())
                .isEqualTo("OCCUPIED");

        Event done = run(id, owner, body);

        assertThat(run(id, owner, body)).isEqualTo(done);
        assertThat(done.resourceVersion()).isEqualTo(3);
        assertThat(events.countByLockerAllocationId(id)).isEqualTo(5);
    }

    @Test
    void userHomeRemainsOwnAndCurrentAllocationIgnoresSearchPageAndHistoryFilter() {
        Event ownerRequest = request(owner, requestBody()),
                privateRequest = request(member, requestBody());
        Home filtered = service.getHome(clubId, owner, false, 9, 9, "일치하지 않음", "CLOSED", null);

        assertThat(filtered.allocations()).isEmpty();
        assertThat(filtered.currentAllocation().id()).isEqualTo(ownerRequest.allocationId());
        assertThat(filtered.canRequest()).isFalse();
        assertThat(home(owner, false).allocations())
                .extracting(Allocation::id)
                .containsExactly(ownerRequest.allocationId());
        assertThatThrownBy(
                        () ->
                                service.getHome(
                                        clubId,
                                        owner,
                                        false,
                                        0,
                                        0,
                                        "",
                                        "ALL",
                                        privateRequest.allocationId()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> detail(privateRequest.allocationId(), owner, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(detail(privateRequest.allocationId(), owner, true).allocation().id())
                .isEqualTo(privateRequest.allocationId());
        assertThatThrownBy(() -> detail(privateRequest.allocationId(), other, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.getDetail(
                                        otherClubId, privateRequest.allocationId(), owner, true, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getResourceDetail(clubId, resource().id(), member, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void resourceMetadataIsVersionedCaseInsensitiveAndPublicFeedContainsOnlyActiveResources() {
        Resource saved =
                service.saveResource(
                        clubId,
                        null,
                        owner,
                        new ResourceRequest("Box A", "보관 위치", "설명", "오프라인 열쇠 수령", true, null));

        assertThatThrownBy(
                        () ->
                                service.saveResource(
                                        clubId,
                                        null,
                                        owner,
                                        new ResourceRequest(
                                                " box a ", "", "", "수령 안내", true, null)))
                .isInstanceOf(SemoException.ConflictException.class);

        service.saveResource(
                clubId,
                saved.id(),
                owner,
                new ResourceRequest("Box A", "새 위치", "설명", "수령 안내", false, 0));

        assertThatThrownBy(
                        () ->
                                service.saveResource(
                                        clubId,
                                        saved.id(),
                                        owner,
                                        new ResourceRequest("Box A", "옛 위치", "", "수령", true, 0)))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(home(member, false).resources()).isEmpty();
        assertThat(home(owner, true).resources()).hasSize(1);

        ResourceDetail detail = service.getResourceDetail(clubId, saved.id(), owner, 0);

        assertThat(detail.events()).hasSize(2);
        assertThat(detail.events().getLast().pickupInstructions()).isEqualTo("오프라인 열쇠 수령");
        assertThat(detail.resource().version()).isEqualTo(1);
    }

    @Test
    void wrongActionTargetDateAndForeignSourceRejectWithoutChangingQueue() {
        Resource resource = resource();
        Event waiting = request(member, requestBody()),
                otherRequest = request(other, requestBody());

        for (String date :
                List.of(
                        "2020-02-30",
                        "2026-1-1",
                        "1999-01-01",
                        now().toLocalDate().plusDays(3).toString(),
                        now().toLocalDate().plusDays(367).toString())) {
            EventRequest body =
                    new EventRequest(
                            key(), "OFFER", 0, waiting.id(), resource.id(), 0, date, null, "제안 근거");

            assertThatThrownBy(() -> run(waiting.allocationId(), owner, body))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThatThrownBy(
                        () ->
                                run(
                                        waiting.allocationId(),
                                        member,
                                        action(
                                                waiting.allocationId(),
                                                "CANCEL_REQUEST",
                                                otherRequest.id())))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                run(
                                        waiting.allocationId(),
                                        member,
                                        new EventRequest(
                                                key(),
                                                "CANCEL_REQUEST",
                                                0,
                                                waiting.id(),
                                                resource.id(),
                                                null,
                                                null,
                                                null,
                                                "취소")))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThat(version(waiting.allocationId())).isZero();
        assertThat(events.countByLockerAllocationId(waiting.allocationId())).isEqualTo(1);
    }

    @Test
    void thirtyRowProjectionAndCurrentOwnThirtyFirstStayBoundedWhileResourcesAndHistoryPage() {
        Event own = request(owner, requestBody());
        Resource first = resource();
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);

        try {
            statistics.clear();
            home(owner, true);

            long small = statistics.getPrepareStatementCount();

            for (int i = 0; i < 30; i++) {
                String user = "locker-batch-" + key();

                addMember(user);
                request(user, requestBody());
                resource();
            }

            statistics.clear();

            Home large = home(owner, true);
            long count = statistics.getPrepareStatementCount();

            assertThat(large.resources()).hasSize(30);
            assertThat(large.hasMoreResources()).isTrue();
            assertThat(large.allocations()).hasSize(30);
            assertThat(large.hasMoreAllocations()).isTrue();
            assertThat(large.allocations())
                    .extracting(Allocation::id)
                    .doesNotContain(own.allocationId());
            assertThat(large.currentAllocation().id()).isEqualTo(own.allocationId());
            assertThat(large.currentAllocation().queuePosition()).isEqualTo(1);
            assertThat(count).isLessThanOrEqualTo(small + 2);

            Home second = service.getHome(clubId, owner, true, 1, 1, "", "ALL", null);

            assertThat(second.resources()).hasSize(1);
            assertThat(second.allocations()).hasSize(1);

            for (int i = 0; i < 31; i++) {
                service.saveResource(
                        clubId,
                        first.id(),
                        owner,
                        new ResourceRequest(first.resourceLabel(), "위치 " + i, "", "수령", true, i));
            }

            ResourceDetail history = service.getResourceDetail(clubId, first.id(), owner, 0);

            assertThat(history.events()).hasSize(30);
            assertThat(history.hasMoreEvents()).isTrue();
            assertThat(service.getResourceDetail(clubId, first.id(), owner, 1).events()).hasSize(2);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul")).truncatedTo(ChronoUnit.MINUTES);
    }

    private RequestRequest requestBody() {
        return new RequestRequest(key(), "개인 물품 장기 보관 신청");
    }

    private Event request(String actor, RequestRequest body) {
        return service.requestAllocation(clubId, actor, body, false);
    }

    private Resource resource() {
        return service.saveResource(
                clubId,
                null,
                owner,
                new ResourceRequest(
                        "사물함-" + key(), "1층", "개인 장기 보관", "운영실에서 열쇠를 받으세요.", true, null));
    }

    private int version(Long id) {
        return allocations.findById(id).orElseThrow().getVersion();
    }

    private EventRequest action(Long id, String action, Long source) {
        return new EventRequest(
                key(), action, version(id), source, null, null, null, null, "처리 근거");
    }

    private EventRequest offerBody(Event waiting, Resource resource) {
        return new EventRequest(
                key(),
                "OFFER",
                version(waiting.allocationId()),
                waiting.id(),
                resource.id(),
                resource.version(),
                now().toLocalDate().plusDays(30).toString(),
                null,
                "순서대로 사물함 제안");
    }

    private Event offer(Event waiting, Resource resource) {
        return run(waiting.allocationId(), owner, offerBody(waiting, resource));
    }

    private Event assigned(String actor) {
        Resource resource = resource();
        Event waiting = request(actor, requestBody()), offer = offer(waiting, resource);

        return run(
                waiting.allocationId(),
                actor,
                action(waiting.allocationId(), "ACCEPT", offer.id()));
    }

    private Event renew(Long id, String actor, Long source, LocalDate requested) {
        return run(
                id,
                actor,
                new EventRequest(
                        key(),
                        "REQUEST_RENEWAL",
                        version(id),
                        source,
                        null,
                        null,
                        null,
                        requested.toString(),
                        "사용 기간 연장 신청"));
    }

    private Event run(Long id, String actor, EventRequest body) {
        return service.command(clubId, id, actor, body, false);
    }

    private Detail detail(Long id, String actor, boolean admin) {
        return service.getDetail(clubId, id, actor, admin, 0);
    }

    private Home home(String actor, boolean admin) {
        return service.getHome(clubId, actor, admin, 0, 0, "", "ALL", null);
    }

    private void set(Long id, String field, Object value) {
        LockerAllocation row = allocations.findById(id).orElseThrow();

        ReflectionTestUtils.setField(row, field, value);
        allocations.save(row);
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id,
                owner,
                new UpdateClubFeaturesRequest(enabled ? List.of("LOCKER_ALLOCATION") : List.of()));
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
                                .displayName(user.equals(other) ? "다른 회원" : "신청 회원")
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
                                        .displayName("사물함 담당자")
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
