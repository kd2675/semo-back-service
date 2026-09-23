package semo.back.service.feature.equipment.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.equipment.vo.EquipmentContracts;
import semo.back.service.feature.reservation.biz.ClubReservationService;
import semo.back.service.feature.reservation.vo.ReservationContracts;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.profile.biz.ProfileUserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
class EquipmentReservationIntegrationTest {
    @Autowired ClubEquipmentService equipment;
    @Autowired ClubReservationService reservations;
    @Autowired EquipmentItemRepository items;
    @Autowired EquipmentLoanRepository loans;
    @Autowired ReservationSpaceRepository spaces;
    @Autowired SpaceReservationRepository bookings;
    @Autowired ClubService clubs;
    @Autowired ClubFeatureService features;
    @Autowired ProfileUserService users;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubPositionRepository positions;
    @Autowired ClubPositionPermissionRepository grants;
    @Autowired ClubMemberPositionRepository assignments;
    @Autowired ClubNotificationRepository notifications;
    private Long clubId;
    private Long otherClubId;
    private String owner;
    private String member;
    private String otherMember;
    private Long memberProfileId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalog);

        String unique = UUID.randomUUID().toString();

        owner = "resource-owner-" + unique;
        member = "resource-member-" + unique;
        otherMember = "resource-other-" + unique;
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "자원 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        otherClubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "다른 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        features.updateClubFeatures(
                clubId,
                owner,
                new UpdateClubFeaturesRequest(List.of("EQUIPMENT_RENTAL", "SPACE_RESERVATION")));
        features.updateClubFeatures(
                otherClubId,
                owner,
                new UpdateClubFeaturesRequest(List.of("EQUIPMENT_RENTAL", "SPACE_RESERVATION")));
        memberProfileId = addMember(member);
        addMember(otherMember);
    }

    @AfterEach
    void clearResources() {
        loans.deleteAll();
        bookings.deleteAll();
        items.deleteAll();
        spaces.deleteAll();
    }

    @Test
    void equipment_fullLifecycle_keepsReturnedHistoryAndNotification() {
        Long id = requestItem(createItem(), member);

        equipmentStatus(id, "APPROVED");
        equipmentStatus(id, "BORROWED");
        equipmentStatus(id, "RETURNED");

        assertThat(equipment.getHome(clubId, member, false, 0, 0, false).requests())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.statusCode()).isEqualTo("RETURNED");
                            assertThat(row.mine()).isTrue();
                        });
        assertThat(notifications.findAll())
                .anyMatch(
                        notification ->
                                ("equipment:" + id + ":RETURNED")
                                                .equals(
                                                        notification
                                                                .getEventKey()
                                                                .substring(
                                                                        notification
                                                                                        .getEventKey()
                                                                                        .indexOf(
                                                                                                ':')
                                                                                + 1))
                                        && notification
                                                .getTargetPath()
                                                .equals("/clubs/" + clubId + "/more/equipment"));
    }

    @Test
    void equipment_otherMemberCannotCancelOrSeeMyRequest() {
        Long id = requestItem(createItem(), member);

        assertThatThrownBy(
                        () ->
                                equipment.changeStatus(
                                        clubId,
                                        id,
                                        otherMember,
                                        new EquipmentContracts.StatusRequest("CANCELLED", "취소"),
                                        true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(equipment.getHome(clubId, otherMember, false, 0, 0, false).requests()).isEmpty();
    }

    @Test
    void equipment_crossClubItemAndRequest_areRejected() {
        Long itemId = createItem();
        Long id = requestItem(itemId, member);

        assertThatThrownBy(
                        () ->
                                equipment.requestLoan(
                                        otherClubId,
                                        owner,
                                        new EquipmentContracts.LoanRequest(
                                                itemId, tomorrow(), "다른 모임")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                equipment.changeStatus(
                                        otherClubId,
                                        id,
                                        owner,
                                        new EquipmentContracts.StatusRequest("APPROVED", "확인"),
                                        false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void equipment_duplicateRequestAndInvalidTransition_areRejected() {
        Long itemId = createItem();
        Long id = requestItem(itemId, member);

        assertThatThrownBy(() -> requestItem(itemId, member))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> equipmentStatus(id, "RETURNED"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void equipment_pendingRequestOnAnotherFeedPage_marksOwnCatalogItem() {
        requestItem(createItem(), member);

        assertThat(equipment.getHome(clubId, member, false, 0, 1, false).items())
                .singleElement()
                .extracting(EquipmentContracts.Item::hasActiveRequest)
                .isEqualTo(true);
    }

    @Test
    void equipment_anotherMembersPendingRequest_keepsOwnCatalogRequestAvailable() {
        requestItem(createItem(), member);

        assertThat(equipment.getHome(clubId, otherMember, false, 0, 0, true).items())
                .singleElement()
                .extracting(EquipmentContracts.Item::hasActiveRequest)
                .isEqualTo(false);
    }

    @Test
    void equipment_cancelledRequest_clearsOwnActiveCatalogState() {
        Long id = requestItem(createItem(), member);

        equipment.changeStatus(
                clubId, id, member, new EquipmentContracts.StatusRequest("CANCELLED", null), true);

        assertThat(equipment.getHome(clubId, member, false, 0, 0, false).items())
                .singleElement()
                .extracting(EquipmentContracts.Item::hasActiveRequest)
                .isEqualTo(false);
    }

    @Test
    void equipment_borrowedRequest_keepsOwnActiveCatalogState() {
        Long id = requestItem(createItem(), member);

        equipmentStatus(id, "APPROVED");
        equipmentStatus(id, "BORROWED");

        assertThat(equipment.getHome(clubId, member, false, 0, 0, true).items())
                .singleElement()
                .extracting(EquipmentContracts.Item::hasActiveRequest)
                .isEqualTo(true);
    }

    @Test
    void equipment_concurrentApprovals_holdOnlyOnePhysicalItem() throws Exception {
        Long itemId = createItem();
        Long first = requestItem(itemId, member);
        Long second = requestItem(itemId, otherMember);

        assertThat(
                        concurrently(
                                () -> equipmentStatus(first, "APPROVED"),
                                () -> equipmentStatus(second, "APPROVED")))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(loans.findAll().stream().filter(loan -> "APPROVED".equals(loan.getStatusCode())))
                .hasSize(1);
    }

    @Test
    void equipment_borrowedItemCannotBeDisabledOrCancelledAndOverdueIsCounted() {
        Long itemId = createItem();
        Long id = requestItem(itemId, member);

        equipmentStatus(id, "APPROVED");
        equipmentStatus(id, "BORROWED");

        assertThatThrownBy(
                        () ->
                                equipment.saveItem(
                                        clubId,
                                        itemId,
                                        owner,
                                        new EquipmentContracts.CatalogRequest(
                                                "물품", null, null, false)))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                equipment.changeStatus(
                                        clubId,
                                        id,
                                        member,
                                        new EquipmentContracts.StatusRequest("CANCELLED", null),
                                        true))
                .isInstanceOf(SemoException.ConflictException.class);

        EquipmentLoan loan = loans.findById(id).orElseThrow();

        ReflectionTestUtils.setField(loan, "dueAt", LocalDateTime.now().minusHours(1));
        loans.save(loan);

        assertThat(loans.countOverdue(clubId, memberProfileId, LocalDateTime.now())).isEqualTo(1);
    }

    @Test
    void features_offBlocksBothApisAndReactivationKeepsData() {
        Long itemId = createItem();
        Long spaceId = createSpace();

        requestItem(itemId, member);
        requestSpace(spaceId, member, tomorrow(), tomorrow().plusHours(1));
        features.updateClubFeatures(clubId, owner, new UpdateClubFeaturesRequest(List.of()));

        assertThatThrownBy(() -> equipment.getHome(clubId, member, false, 0, 0, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () ->
                                reservations.getHome(
                                        clubId, member, false, 0, 0, true, LocalDate.now(), 0))
                .isInstanceOf(SemoException.ForbiddenException.class);

        features.updateClubFeatures(
                clubId,
                owner,
                new UpdateClubFeaturesRequest(List.of("EQUIPMENT_RENTAL", "SPACE_RESERVATION")));

        assertThat(equipment.getHome(clubId, member, false, 0, 0, true).requests()).hasSize(1);
        assertThat(
                        reservations
                                .getHome(clubId, member, false, 0, 0, true, LocalDate.now(), 0)
                                .requests())
                .hasSize(1);
    }

    @Test
    void delegatedView_isReadOnlyAndManageAllowsOperations() {
        assertThatThrownBy(() -> equipment.getHome(clubId, member, true, 0, 0, true))
                .isInstanceOf(SemoException.ForbiddenException.class);

        grant(memberProfileId, ClubCapability.EQUIPMENT_VIEW, ClubCapability.RESERVATION_VIEW);

        assertThat(equipment.getHome(clubId, member, true, 0, 0, true).canManage()).isFalse();
        assertThat(
                        reservations
                                .getHome(clubId, member, true, 0, 0, true, LocalDate.now(), 0)
                                .canManage())
                .isFalse();
        assertThatThrownBy(
                        () ->
                                equipment.saveItem(
                                        clubId,
                                        null,
                                        member,
                                        new EquipmentContracts.CatalogRequest(
                                                "멤버 물품", null, null, true)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () ->
                                reservations.saveSpace(
                                        clubId,
                                        null,
                                        member,
                                        new ReservationContracts.CatalogRequest(
                                                "멤버 공간", null, null, true)))
                .isInstanceOf(SemoException.ForbiddenException.class);

        grant(memberProfileId, ClubCapability.EQUIPMENT_MANAGE, ClubCapability.RESERVATION_MANAGE);

        assertThat(
                        equipment
                                .saveItem(
                                        clubId,
                                        null,
                                        member,
                                        new EquipmentContracts.CatalogRequest(
                                                "멤버 물품", null, null, true))
                                .id())
                .isPositive();
        assertThat(
                        reservations
                                .saveSpace(
                                        clubId,
                                        null,
                                        member,
                                        new ReservationContracts.CatalogRequest(
                                                "멤버 공간", null, null, true))
                                .id())
                .isPositive();
    }

    @Test
    void reservation_adjacentTimesAreAllowedAndOverlapsAreRejected() {
        Long spaceId = createSpace();
        LocalDateTime start = tomorrow();
        Long first = requestSpace(spaceId, member, start, start.plusHours(1));

        bookingStatus(first, "APPROVED");

        Long adjacent = requestSpace(spaceId, otherMember, start.plusHours(1), start.plusHours(2));

        assertThat(bookingStatus(adjacent, "APPROVED").statusCode()).isEqualTo("APPROVED");
        assertThatThrownBy(
                        () ->
                                requestSpace(
                                        spaceId,
                                        otherMember,
                                        start.plusMinutes(30),
                                        start.plusHours(2)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void reservation_concurrentOverlappingApprovals_onlyOneSucceeds() throws Exception {
        Long spaceId = createSpace();
        LocalDateTime start = tomorrow();
        Long first = requestSpace(spaceId, member, start, start.plusHours(2));
        Long second = requestSpace(spaceId, otherMember, start.plusHours(1), start.plusHours(3));

        assertThat(
                        concurrently(
                                () -> bookingStatus(first, "APPROVED"),
                                () -> bookingStatus(second, "APPROVED")))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
    }

    @Test
    void reservation_duplicateOwnPendingRequest_isRejected() {
        Long spaceId = createSpace();
        LocalDateTime start = tomorrow();

        requestSpace(spaceId, member, start, start.plusHours(2));

        assertThatThrownBy(
                        () -> requestSpace(spaceId, member, start.plusHours(1), start.plusHours(3)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void reservation_otherClubAndOtherMemberCannotManageRequest() {
        Long spaceId = createSpace();
        Long id = requestSpace(spaceId, member, tomorrow(), tomorrow().plusHours(1));

        assertThatThrownBy(
                        () ->
                                reservations.changeStatus(
                                        clubId,
                                        id,
                                        otherMember,
                                        new ReservationContracts.StatusRequest("CANCELLED", null),
                                        true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () ->
                                reservations.changeStatus(
                                        otherClubId,
                                        id,
                                        owner,
                                        new ReservationContracts.StatusRequest("APPROVED", null),
                                        false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                reservations.requestBooking(
                                        otherClubId,
                                        owner,
                                        new ReservationContracts.BookingRequest(
                                                spaceId,
                                                tomorrow(),
                                                tomorrow().plusHours(1),
                                                "외부")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void reservation_cancelPreservesHistoryAndReleasesTime() {
        Long spaceId = createSpace();
        LocalDateTime start = tomorrow();
        Long id = requestSpace(spaceId, member, start, start.plusHours(1));

        bookingStatus(id, "APPROVED");
        reservations.changeStatus(
                clubId,
                id,
                member,
                new ReservationContracts.StatusRequest("CANCELLED", null),
                true);

        assertThat(requestSpace(spaceId, otherMember, start, start.plusHours(1))).isPositive();
        assertThat(
                        reservations
                                .getHome(clubId, member, false, 0, 0, false, start.toLocalDate(), 0)
                                .requests())
                .singleElement()
                .extracting(ReservationContracts.Booking::statusCode)
                .isEqualTo("CANCELLED");
    }

    @Test
    void reservation_completionRequiresEndAndKeepsCompletedRecord() {
        Long id = requestSpace(createSpace(), member, tomorrow(), tomorrow().plusHours(1));

        bookingStatus(id, "APPROVED");

        assertThatThrownBy(() -> bookingStatus(id, "COMPLETED"))
                .isInstanceOf(SemoException.ConflictException.class);

        SpaceReservation booking = bookings.findById(id).orElseThrow();

        ReflectionTestUtils.setField(booking, "startAt", LocalDateTime.now().minusHours(2));
        ReflectionTestUtils.setField(booking, "endAt", LocalDateTime.now().minusHours(1));
        bookings.save(booking);

        assertThat(bookingStatus(id, "COMPLETED").statusCode()).isEqualTo("COMPLETED");
    }

    @Test
    void reservation_invalidTimesAndDisablingBookedSpaceAreRejected() {
        Long spaceId = createSpace();

        assertThatThrownBy(
                        () -> requestSpace(spaceId, member, tomorrow(), tomorrow().minusHours(1)))
                .isInstanceOf(SemoException.ValidationException.class);

        Long id = requestSpace(spaceId, member, tomorrow(), tomorrow().plusHours(1));

        bookingStatus(id, "APPROVED");

        assertThatThrownBy(
                        () ->
                                reservations.saveSpace(
                                        clubId,
                                        spaceId,
                                        owner,
                                        new ReservationContracts.CatalogRequest(
                                                "공간", null, null, false)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void reservation_sharedScheduleDoesNotExposeAnotherMembersPurpose() {
        LocalDateTime start = tomorrow();
        Long id = requestSpace(createSpace(), member, start, start.plusHours(1));

        bookingStatus(id, "APPROVED");

        var home =
                reservations.getHome(
                        clubId, otherMember, false, 0, 0, true, start.toLocalDate(), 0);

        assertThat(home.requests()).isEmpty();
        assertThat(home.slots())
                .singleElement()
                .extracting(ReservationContracts.Slot::id)
                .isEqualTo(id);
    }

    private Long createItem() {
        return equipment
                .saveItem(
                        clubId,
                        null,
                        owner,
                        new EquipmentContracts.CatalogRequest("프로젝터 1호", "케이스와 함께 반납", "창고", true))
                .id();
    }

    private Long createSpace() {
        return reservations
                .saveSpace(
                        clubId,
                        null,
                        owner,
                        new ReservationContracts.CatalogRequest("연습실", "사용 후 정리", "2층", true))
                .id();
    }

    private LocalDateTime tomorrow() {
        return LocalDate.now().plusDays(1).atTime(10, 0);
    }

    private Long requestItem(Long itemId, String user) {
        return equipment
                .requestLoan(
                        clubId,
                        user,
                        new EquipmentContracts.LoanRequest(itemId, tomorrow(), "정기 모임 준비"))
                .id();
    }

    private Long requestSpace(Long spaceId, String user, LocalDateTime start, LocalDateTime end) {
        return reservations
                .requestBooking(
                        clubId,
                        user,
                        new ReservationContracts.BookingRequest(spaceId, start, end, "정기 연습"))
                .id();
    }

    private EquipmentContracts.Loan equipmentStatus(Long id, String status) {
        return equipment.changeStatus(
                clubId, id, owner, new EquipmentContracts.StatusRequest(status, "운영 확인"), false);
    }

    private ReservationContracts.Booking bookingStatus(Long id, String status) {
        return reservations.changeStatus(
                clubId, id, owner, new ReservationContracts.StatusRequest(status, "운영 확인"), false);
    }

    private Long addMember(String key) {
        Long userId = users.resolveProfileId(key, "회원");
        ClubMember membership =
                members.save(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(userId)
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        return profiles.save(
                        ClubProfile.builder()
                                .clubMemberId(membership.getClubMemberId())
                                .displayName("회원")
                                .build())
                .getClubProfileId();
    }

    private void grant(Long profileId, ClubCapability... capabilities) {
        Long positionId =
                positions
                        .save(
                                ClubPosition.builder()
                                        .clubId(clubId)
                                        .positionCode(UUID.randomUUID().toString())
                                        .displayName("위임 담당자")
                                        .active(true)
                                        .build())
                        .getClubPositionId();

        for (var capability : capabilities) {
            grants.save(
                    ClubPositionPermission.builder()
                            .clubPositionId(positionId)
                            .permissionKey(capability.permissionKey())
                            .build());
        }

        assignments.save(
                ClubMemberPosition.builder()
                        .clubMemberId(profiles.findById(profileId).orElseThrow().getClubMemberId())
                        .clubPositionId(positionId)
                        .assignedAt(LocalDateTime.now())
                        .build());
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
                                    throw new IllegalStateException("시작 대기 시간 초과");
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
                throw new IllegalStateException("준비 대기 시간 초과");
            }

            start.countDown();

            return List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS));
        }
    }
}
