package semo.back.service.feature.consumable.biz;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.ClubMemberPosition;
import semo.back.service.database.pub.entity.ClubPosition;
import semo.back.service.database.pub.entity.ClubPositionPermission;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.ConsumableItem;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.consumable.vo.ConsumableContracts.*;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.profile.biz.ProfileUserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_consumables_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_consumables_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubConsumableServiceIntegrationTest {
    @Autowired ClubConsumableService service;
    @Autowired ConsumableItemRepository items;
    @Autowired ConsumableRequestRepository requests;
    @Autowired ConsumableMovementRepository movements;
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

        owner = "stock-owner-" + unique;
        member = "stock-member-" + unique;
        otherMember = "stock-other-" + unique;
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "재고 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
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
        memberProfileId = addMember(member);
        addMember(otherMember);
    }

    @AfterEach
    void clearStock() {
        movements.deleteAll();
        requests.deleteAll();
        items.deleteAll();
    }

    @Test
    void createItem_startsWithZeroAndKeepsFindingInformation() {
        assertThat(service.saveItem(clubId, null, owner, catalogRequest(true)))
                .satisfies(
                        item -> {
                            assertThat(item.quantity()).isZero();
                            assertThat(item.location()).isEqualTo("1층 창고 A-2");
                            assertThat(item.unit()).isEqualTo("통");
                            assertThat(item.lowStock()).isTrue();
                        });
    }

    @Test
    void lifecycle_receiptAdjustmentFulfillment_keepsBalancedLedgerAndNotification() {
        Long itemId = createItem();

        receipt(itemId, 10);
        service.addMovement(
                clubId,
                itemId,
                owner,
                new MovementRequest(key(), "ADJUSTMENT", 8, 10, "실사 중 파손 2통 확인"));

        Long id = request(itemId, member, 3);

        assertThat(quantity(itemId)).isEqualTo(8);

        status(id, "FULFILLED", "행사 준비용 지급");

        assertThat(quantity(itemId)).isEqualTo(5);
        assertThat(movements.sumDelta(itemId)).isEqualTo(5);
        assertThat(movements.countByConsumableRequestId(id)).isEqualTo(1);
        assertThat(service.getMovements(clubId, itemId, owner, 0).movements())
                .extracting(Movement::balanceAfter)
                .containsExactly(5, 8, 10);
        assertThat(notifications.findAll())
                .anyMatch(
                        notification ->
                                ("/clubs/"
                                                + clubId
                                                + "/more/consumables?view=requests&status=ALL&requestId="
                                                + id)
                                        .equals(notification.getTargetPath()));
    }

    @Test
    void receipt_replayAfterLaterMovement_returnsOriginalWithoutChangingStock() {
        Long itemId = createItem();
        MovementRequest body = new MovementRequest(key(), "RECEIPT", 10, null, "구매 입고");
        Movement original = service.addMovement(clubId, itemId, owner, body);

        receipt(itemId, 5);

        assertThat(service.addMovement(clubId, itemId, owner, body).id()).isEqualTo(original.id());
        assertThat(quantity(itemId)).isEqualTo(15);
        assertThat(movements.sumDelta(itemId)).isEqualTo(15);
    }

    @Test
    void movement_sameKeyWithDifferentBodyOrItem_returnsConflict() {
        Long itemId = createItem();
        Long otherItem = createItem();
        String operation = key();

        service.addMovement(
                clubId, itemId, owner, new MovementRequest(operation, "RECEIPT", 5, null, "입고"));

        for (MovementRequest body :
                List.of(
                        new MovementRequest(operation, "RECEIPT", 6, null, "입고"),
                        new MovementRequest(operation, "RECEIPT", 5, null, "다른 사유"),
                        new MovementRequest(operation, "ADJUSTMENT", 5, 5, "입고"))) {
            assertThatThrownBy(() -> service.addMovement(clubId, itemId, owner, body))
                    .isInstanceOf(SemoException.ConflictException.class);
        }

        assertThatThrownBy(
                        () ->
                                service.addMovement(
                                        clubId,
                                        otherItem,
                                        owner,
                                        new MovementRequest(operation, "RECEIPT", 5, null, "입고")))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(quantity(otherItem)).isZero();
    }

    @Test
    void movement_sameKeyAcrossDifferentClubs_isIndependent() {
        Long itemId = createItem();
        Long otherItem = service.saveItem(otherClubId, null, owner, catalogRequest(true)).id();
        MovementRequest body = new MovementRequest(key(), "RECEIPT", 3, null, "입고");

        service.addMovement(clubId, itemId, owner, body);

        assertThat(service.addMovement(otherClubId, otherItem, owner, body).balanceAfter())
                .isEqualTo(3);
    }

    @Test
    void concurrentSameKeyOnDifferentItems_oneCommitsAndOtherRollsBackWithConflict()
            throws Exception {
        Long first = createItem();
        Long second = createItem();
        MovementRequest body = new MovementRequest(key(), "RECEIPT", 1, null, "동일 작업 경합");

        assertThat(
                        concurrently(
                                () -> service.addMovement(clubId, first, owner, body),
                                () -> service.addMovement(clubId, second, owner, body)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(List.of(quantity(first), quantity(second))).containsExactlyInAnyOrder(1, 0);
        assertThat(movements.findAll()).hasSize(1);
    }

    @Test
    void concurrentFulfillments_lastStockIsIssuedExactlyOnce() throws Exception {
        Long itemId = createItem();

        receipt(itemId, 1);

        Long first = request(itemId, member, 1);
        Long second = request(itemId, otherMember, 1);

        assertThat(
                        concurrently(
                                () -> status(first, "FULFILLED", "지급"),
                                () -> status(second, "FULFILLED", "지급")))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(quantity(itemId)).isZero();
        assertThat(movements.sumDelta(itemId)).isZero();
        assertThat(requests.findAll())
                .extracting(row -> row.getStatusCode())
                .containsExactlyInAnyOrder("FULFILLED", "REQUESTED");
    }

    @Test
    void concurrentSameFulfillment_retryIsIdempotent() throws Exception {
        Long itemId = createItem();

        receipt(itemId, 2);

        Long id = request(itemId, member, 1);

        assertThat(
                        concurrently(
                                () -> status(id, "FULFILLED", "지급"),
                                () -> status(id, "FULFILLED", "지급")))
                .containsExactly("OK", "OK");
        assertThat(quantity(itemId)).isEqualTo(1);
        assertThat(movements.countByConsumableRequestId(id)).isEqualTo(1);
    }

    @Test
    void concurrentFulfillmentAndSelfCancel_onlyWinningTerminalChangesStock() throws Exception {
        Long itemId = createItem();

        receipt(itemId, 1);

        Long id = request(itemId, member, 1);

        assertThat(
                        concurrently(
                                () -> status(id, "FULFILLED", null),
                                () -> service.changeStatus(clubId, id, member, null, true)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        String terminal = requests.findById(id).orElseThrow().getStatusCode();

        assertThat(terminal).isIn("FULFILLED", "CANCELLED");

        boolean fulfilled = "FULFILLED".equals(terminal);

        assertThat(quantity(itemId)).isEqualTo(fulfilled ? 0 : 1);
        assertThat(movements.countByConsumableRequestId(id)).isEqualTo(fulfilled ? 1 : 0);
        assertThat(movements.sumDelta(itemId)).isEqualTo(quantity(itemId));
    }

    @Test
    void adjustment_staleSnapshotFailsButExactRetryRemainsSafe() {
        Long itemId = createItem();

        receipt(itemId, 5);

        MovementRequest body = new MovementRequest(key(), "ADJUSTMENT", 3, 5, "실사");
        Movement original = service.addMovement(clubId, itemId, owner, body);

        receipt(itemId, 1);

        assertThatThrownBy(
                        () ->
                                service.addMovement(
                                        clubId,
                                        itemId,
                                        owner,
                                        new MovementRequest(key(), "ADJUSTMENT", 1, 5, "오래된 실사")))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(service.addMovement(clubId, itemId, owner, body).id()).isEqualTo(original.id());
        assertThat(quantity(itemId)).isEqualTo(4);
        assertThat(movements.sumDelta(itemId)).isEqualTo(4);
    }

    @Test
    void fulfillment_insufficientStockPreservesPendingAndAllowsRetryAfterReceipt() {
        Long itemId = createItem();
        Long id = request(itemId, member, 2);

        assertThatThrownBy(() -> status(id, "FULFILLED", null))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(requests.findById(id).orElseThrow().getStatusCode()).isEqualTo("REQUESTED");
        assertThat(movements.countByConsumableRequestId(id)).isZero();

        receipt(itemId, 2);

        assertThat(status(id, "FULFILLED", null).statusCode()).isEqualTo("FULFILLED");
    }

    @Test
    void cancelAndReject_areTerminalAndDoNotAffectInventory() {
        Long itemId = createItem();

        receipt(itemId, 5);

        Long cancelled = request(itemId, member, 2);

        service.changeStatus(clubId, cancelled, member, null, true);

        assertThat(service.changeStatus(clubId, cancelled, member, null, true).statusCode())
                .isEqualTo("CANCELLED");
        assertThatThrownBy(() -> status(cancelled, "FULFILLED", null))
                .isInstanceOf(SemoException.ConflictException.class);

        Long rejected = request(itemId, member, 2);

        assertThatThrownBy(() -> status(rejected, "REJECTED", " "))
                .isInstanceOf(SemoException.ValidationException.class);

        status(rejected, "REJECTED", "신청 목적 확인 필요");

        assertThat(status(rejected, "REJECTED", "신청 목적 확인 필요").statusCode()).isEqualTo("REJECTED");
        assertThatThrownBy(() -> status(rejected, "REJECTED", "이전 사유 변경"))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> service.changeStatus(clubId, rejected, member, null, true))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(quantity(itemId)).isEqualTo(5);
        assertThat(movements.findAll()).hasSize(1);
    }

    @Test
    void ownPendingDuplicateIsRejected_otherMembersRemainIndependent() {
        Long itemId = createItem();

        request(itemId, member, 1);

        assertThatThrownBy(() -> request(itemId, member, 2))
                .isInstanceOf(SemoException.ConflictException.class);

        request(itemId, otherMember, 1);

        assertThat(home(member, false).pendingCount()).isEqualTo(1);
        assertThat(home(owner, true).pendingCount()).isEqualTo(2);
    }

    @Test
    void requestScope_preventsOtherMembersReadingOrCancelling_andDeepLinkIncludesTerminal() {
        Long id = request(createItem(), member, 1);

        assertThat(home(otherMember, false).requests()).isEmpty();
        assertThatThrownBy(() -> service.changeStatus(clubId, id, otherMember, null, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () ->
                                service.getHome(
                                        clubId,
                                        otherMember,
                                        false,
                                        0,
                                        0,
                                        "",
                                        "",
                                        "ALL",
                                        false,
                                        false,
                                        id))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        service.changeStatus(clubId, id, member, null, true);

        assertThat(
                        service.getHome(
                                        clubId,
                                        member,
                                        false,
                                        0,
                                        0,
                                        "",
                                        "no match",
                                        "REQUESTED",
                                        false,
                                        false,
                                        id)
                                .requests())
                .singleElement()
                .extracting(RequestRow::statusCode)
                .isEqualTo("CANCELLED");
    }

    @Test
    void crossClubIdentifiers_areRejectedForCatalogLedgerAndRequests() {
        Long itemId = createItem();
        Long id = request(itemId, member, 1);

        assertThatThrownBy(() -> service.saveItem(otherClubId, itemId, owner, catalogRequest(true)))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getMovements(otherClubId, itemId, owner, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.addMovement(
                                        otherClubId,
                                        itemId,
                                        owner,
                                        new MovementRequest(key(), "RECEIPT", 1, null, "외부")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.createRequest(
                                        otherClubId, owner, new RequestCreate(itemId, 1, "외부")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.changeStatus(
                                        otherClubId,
                                        id,
                                        owner,
                                        new StatusRequest("FULFILLED", null),
                                        false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void delegatedViewIsReadOnly_manageCanIssueAndReceiveNotifications() {
        Long itemId = createItem();

        assertThatThrownBy(() -> home(member, true))
                .isInstanceOf(SemoException.ForbiddenException.class);

        grant(memberProfileId, ClubCapability.CONSUMABLE_VIEW);

        assertThat(home(member, true).canManage()).isFalse();
        assertThat(service.getMovements(clubId, itemId, member, 0).movements()).isEmpty();
        assertThatThrownBy(() -> service.saveItem(clubId, null, member, catalogRequest(true)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () ->
                                service.addMovement(
                                        clubId,
                                        itemId,
                                        member,
                                        new MovementRequest(key(), "RECEIPT", 1, null, "입고")))
                .isInstanceOf(SemoException.ForbiddenException.class);

        Long id = request(itemId, otherMember, 1);

        assertThatThrownBy(
                        () ->
                                service.changeStatus(
                                        clubId,
                                        id,
                                        member,
                                        new StatusRequest("REJECTED", "반려"),
                                        false))
                .isInstanceOf(SemoException.ForbiddenException.class);

        grant(memberProfileId, ClubCapability.CONSUMABLE_MANAGE);

        assertThat(
                        service.addMovement(
                                        clubId,
                                        itemId,
                                        member,
                                        new MovementRequest(key(), "RECEIPT", 1, null, "입고"))
                                .balanceAfter())
                .isEqualTo(1);
        assertThat(
                        service.changeStatus(
                                        clubId,
                                        id,
                                        member,
                                        new StatusRequest("FULFILLED", null),
                                        false)
                                .statusCode())
                .isEqualTo("FULFILLED");

        Long next = request(itemId, otherMember, 1);
        Long userProfileId =
                members.findById(profiles.findById(memberProfileId).orElseThrow().getClubMemberId())
                        .orElseThrow()
                        .getProfileId();

        assertThat(notifications.findAll())
                .anyMatch(
                        notification ->
                                userProfileId.equals(notification.getProfileId())
                                        && ("/clubs/"
                                                        + clubId
                                                        + "/admin/more/consumables?view=requests&status=ALL&requestId="
                                                        + next)
                                                .equals(notification.getTargetPath()));
    }

    @Test
    void inactiveMembershipCannotReadOrMutateEvenWithDelegatedPermission() {
        Long itemId = createItem();

        grant(memberProfileId, ClubCapability.CONSUMABLE_MANAGE);

        ClubMember membership =
                members.findById(profiles.findById(memberProfileId).orElseThrow().getClubMemberId())
                        .orElseThrow();

        membership.updateMembershipStatus("LEFT");
        members.save(membership);

        assertThatThrownBy(() -> home(member, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.addMovement(
                                        clubId,
                                        itemId,
                                        member,
                                        new MovementRequest(key(), "RECEIPT", 1, null, "입고")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void featureOff_blocksEveryEntryPointAndReactivationPreservesHistory() {
        Long itemId = createItem();

        receipt(itemId, 3);

        Long id = request(itemId, member, 1);

        enable(clubId, false);

        assertThatThrownBy(() -> home(member, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> home(owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.getMovements(clubId, itemId, owner, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.saveItem(clubId, null, owner, catalogRequest(true)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> receipt(itemId, 1))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> request(itemId, otherMember, 1))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.changeStatus(clubId, id, member, null, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> status(id, "FULFILLED", null))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(home(member, false).requests()).hasSize(1);
        assertThat(quantity(itemId)).isEqualTo(3);
        assertThat(service.getMovements(clubId, itemId, owner, 0).movements()).hasSize(1);
    }

    @Test
    void archivePendingItem_requiresClosureAndPreservesHistoricalSnapshots() {
        Long itemId = createItem();

        receipt(itemId, 3);

        Long id = request(itemId, member, 1);

        assertThatThrownBy(() -> service.saveItem(clubId, itemId, owner, catalogRequest(false)))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                service.saveItem(
                                        clubId,
                                        itemId,
                                        owner,
                                        new CatalogRequest("새 이름", "", "", "개", 1, true)))
                .isInstanceOf(SemoException.ConflictException.class);

        status(id, "REJECTED", "품목 중지 예정");
        service.saveItem(
                clubId, itemId, owner, new CatalogRequest("보관용 이름", "", "창고 B", "통", 1, false));

        assertThat(home(member, false).items()).isEmpty();
        assertThat(home(owner, true).items())
                .singleElement()
                .extracting(Item::active)
                .isEqualTo(false);
        assertThat(home(member, false).requests())
                .singleElement()
                .extracting(RequestRow::itemName)
                .isEqualTo("셔틀콕");
        assertThat(service.getMovements(clubId, itemId, owner, 0).movements())
                .singleElement()
                .extracting(Movement::itemName)
                .isEqualTo("셔틀콕");
        assertThatThrownBy(() -> request(itemId, member, 1))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> receipt(itemId, 1))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void quantityBoundsAndReasons_areEnforcedWithoutInventoryChanges() {
        Long itemId = createItem();

        for (int invalid : List.of(-1, 0, 1_000_001, Integer.MAX_VALUE)) {
            assertThatThrownBy(() -> receipt(itemId, invalid))
                    .isInstanceOf(SemoException.ValidationException.class);
            assertThatThrownBy(() -> request(itemId, member, invalid))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThatThrownBy(
                        () ->
                                service.addMovement(
                                        clubId,
                                        itemId,
                                        owner,
                                        new MovementRequest("bad-key", "RECEIPT", 1, null, "입고")))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThatThrownBy(
                        () ->
                                service.addMovement(
                                        clubId,
                                        itemId,
                                        owner,
                                        new MovementRequest(key(), "ADJUSTMENT", 1, null, "실사")))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThatThrownBy(
                        () ->
                                service.addMovement(
                                        clubId,
                                        itemId,
                                        owner,
                                        new MovementRequest(key(), "RECEIPT", 1, null, " ")))
                .isInstanceOf(SemoException.ValidationException.class);

        receipt(itemId, 1_000_000);

        assertThatThrownBy(() -> receipt(itemId, 1))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(quantity(itemId)).isEqualTo(1_000_000);
    }

    @Test
    void catalogAndRequests_searchAndPageWithinMemberScope() {
        for (int i = 0; i < 31; i++) {
            items.save(
                    ConsumableItem.builder()
                            .clubId(clubId)
                            .name("대량 " + i)
                            .description("분류 A")
                            .location("")
                            .unit("개")
                            .quantity(0)
                            .lowStockThreshold(0)
                            .active(true)
                            .build());
        }

        assertThat(home(member, false).items()).hasSize(30);
        assertThat(home(member, false).hasMoreItems()).isTrue();
        assertThat(
                        service.getHome(
                                        clubId, member, false, 1, 0, "", "", "ALL", false, false,
                                        null)
                                .items())
                .hasSize(1);

        Long itemId = createItem();

        request(itemId, member, 1);
        request(itemId, otherMember, 1);

        assertThat(
                        service.getHome(
                                clubId,
                                member,
                                false,
                                0,
                                0,
                                "셔틀콕",
                                "행사",
                                "REQUESTED",
                                true,
                                true,
                                null))
                .satisfies(
                        home -> {
                            assertThat(home.items()).hasSize(1);
                            assertThat(home.requests())
                                    .singleElement()
                                    .extracting(RequestRow::mine)
                                    .isEqualTo(true);
                        });
        assertThatThrownBy(
                        () ->
                                service.getHome(
                                        clubId, member, false, -1, 0, "", "", "ALL", false, false,
                                        null))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    private CatalogRequest catalogRequest(boolean active) {
        return new CatalogRequest("셔틀콕", "행사 준비용", "1층 창고 A-2", "통", 2, active);
    }

    private Long createItem() {
        return service.saveItem(clubId, null, owner, catalogRequest(true)).id();
    }

    private Movement receipt(Long itemId, int amount) {
        return service.addMovement(
                clubId,
                itemId,
                owner,
                new MovementRequest(key(), "RECEIPT", amount, null, "구매 입고"));
    }

    private Long request(Long itemId, String user, int amount) {
        return service.createRequest(clubId, user, new RequestCreate(itemId, amount, "행사 준비")).id();
    }

    private RequestRow status(Long id, String status, String note) {
        return service.changeStatus(clubId, id, owner, new StatusRequest(status, note), false);
    }

    private int quantity(Long itemId) {
        return items.findById(itemId).orElseThrow().getQuantity();
    }

    private Home home(String user, boolean admin) {
        return service.getHome(clubId, user, admin, 0, 0, "", "", "ALL", true, false, null);
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id,
                owner,
                new UpdateClubFeaturesRequest(enabled ? List.of("CONSUMABLE_STOCK") : List.of()));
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

    private void grant(Long profileId, ClubCapability capability) {
        Long positionId =
                positions
                        .save(
                                ClubPosition.builder()
                                        .clubId(clubId)
                                        .positionCode(key())
                                        .displayName("재고 담당자")
                                        .active(true)
                                        .build())
                        .getClubPositionId();

        grants.save(
                ClubPositionPermission.builder()
                        .clubPositionId(positionId)
                        .permissionKey(capability.permissionKey())
                        .build());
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
