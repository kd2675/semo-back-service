package semo.back.service.feature.groupbuy.biz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.ClubMemberPositionRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubNotificationRepository;
import semo.back.service.database.pub.repository.ClubPositionPermissionRepository;
import semo.back.service.database.pub.repository.ClubPositionRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.database.pub.repository.GroupBuyCampaignRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyCampaignRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyDetailResponse;
import semo.back.service.feature.groupbuy.vo.GroupBuyOptionRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyOrderRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyOrderCloseRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyStatusRequest;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_groupbuy_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_groupbuy_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubGroupBuyServiceTest {
    @Autowired private ClubGroupBuyService service;
    @Autowired private ClubService clubService;
    @Autowired private ClubFeatureService features;
    @Autowired private FeatureCatalogRepository catalogs;
    @Autowired private GroupBuyCampaignRepository campaigns;
    @Autowired private ProfileUserRepository users;
    @Autowired private ClubMemberRepository members;
    @Autowired private ClubProfileRepository profiles;
    @Autowired private ClubPositionRepository positions;
    @Autowired private ClubMemberPositionRepository assignments;
    @Autowired private ClubPositionPermissionRepository permissions;
    @Autowired private ClubNotificationRepository notifications;
    private Long clubId;
    private String owner;
    private String member;
    private String another;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalogs);
        owner = "group-owner-" + UUID.randomUUID();
        member = "group-member-" + UUID.randomUUID();
        another = "group-member-" + UUID.randomUUID();
        clubId =
                clubService
                        .createClub(
                                owner,
                                "공동구매 운영자",
                                new CreateClubRequest(
                                        "공동구매 테스트", null, "OTHER", "PUBLIC", "OPEN", null))
                        .clubId();
        features.updateClubFeatures(
                clubId, owner, new UpdateClubFeaturesRequest(List.of("GROUP_BUY")));
        addMember(member);
        addMember(another);
    }

    @Test
    void lifecycle_financeDisabled_completesIndependentGroupBuy() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 2));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");
        service.distribute(clubId, detail.campaign().campaignId(), order.orderId(), owner);

        assertThat(status(detail, "COMPLETED").campaign().statusCode()).isEqualTo("COMPLETED");
    }

    @Test
    void apply_decimalUnitPrice_preservesExactTotal() {
        var detail = open(5);

        assertThat(
                        service.apply(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        member,
                                        new GroupBuyOrderRequest(
                                                detail.options().getFirst().optionId(), 3))
                                .totalAmount())
                .isEqualTo("30.30");
    }

    @Test
    void create_excessPricePrecision_rejectsRounding() {
        assertThatThrownBy(() -> service.create(clubId, owner, request(new BigDecimal("0.001"), 3)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void create_negativePrice_rejectsInvalidAmount() {
        assertThatThrownBy(() -> service.create(clubId, owner, request(new BigDecimal("-1"), 3)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void create_memberWithoutPermission_rejectsOperation() {
        assertThatThrownBy(
                        () -> service.create(clubId, member, request(new BigDecimal("10.10"), 3)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void getHome_featureOff_rejectsAccessAndRetainsRecords() {
        var detail = open(5);

        features.updateClubFeatures(clubId, owner, new UpdateClubFeaturesRequest(List.of()));

        assertThatThrownBy(
                        () ->
                                service.getDetail(
                                        clubId, detail.campaign().campaignId(), member, false, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void getDetail_otherClub_rejectsCrossClubRecord() {
        var detail = open(5);
        Long otherClub =
                clubService
                        .createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "다른 모임", null, "OTHER", "PUBLIC", "OPEN", null))
                        .clubId();

        features.updateClubFeatures(
                otherClub, owner, new UpdateClubFeaturesRequest(List.of("GROUP_BUY")));

        assertThatThrownBy(
                        () ->
                                service.getDetail(
                                        otherClub, detail.campaign().campaignId(), owner, true, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void getDetail_unpublishedDraft_hidesFromMembers() {
        var detail = service.create(clubId, owner, request(new BigDecimal("10.10"), 5));

        assertThatThrownBy(
                        () ->
                                service.getDetail(
                                        clubId, detail.campaign().campaignId(), member, false, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void getAdminDetail_memberWithoutPermission_rejectsRosterExposure() {
        var detail = open(5);

        assertThatThrownBy(
                        () ->
                                service.getDetail(
                                        clubId, detail.campaign().campaignId(), member, true, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void getMemberDetail_existingOrders_neverReturnsOtherMembersRoster() {
        var detail = open(5);

        service.apply(
                clubId,
                detail.campaign().campaignId(),
                another,
                new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        assertThat(
                        service.getDetail(clubId, detail.campaign().campaignId(), member, false, 0)
                                .orders())
                .isEmpty();
    }

    @Test
    void apply_duplicateMember_rejectsSecondOrder() {
        var detail = open(5);
        var request = new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1);

        service.apply(clubId, detail.campaign().campaignId(), member, request);

        assertThatThrownBy(
                        () ->
                                service.apply(
                                        clubId, detail.campaign().campaignId(), member, request))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void apply_otherCampaignOption_rejectsForeignOption() {
        var first = open(5);
        var second = open(5);

        assertThatThrownBy(
                        () ->
                                service.apply(
                                        clubId,
                                        first.campaign().campaignId(),
                                        member,
                                        new GroupBuyOrderRequest(
                                                second.options().getFirst().optionId(), 1)))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void cancelMine_otherMembersOrder_leavesTheirOrderActive() {
        var detail = open(5);

        service.apply(
                clubId,
                detail.campaign().campaignId(),
                another,
                new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        assertThatThrownBy(() -> service.cancelMine(clubId, detail.campaign().campaignId(), member))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void cancelMine_thenReapply_reusesOrderAndReleasesQuantity() {
        var detail = open(1);
        var request = new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1);
        var first = service.apply(clubId, detail.campaign().campaignId(), member, request);

        service.cancelMine(clubId, detail.campaign().campaignId(), member);

        assertThat(service.apply(clubId, detail.campaign().campaignId(), member, request).orderId())
                .isEqualTo(first.orderId());
    }

    @Test
    void apply_afterDeadline_rejectsEvenWhileCampaignStillOpen() {
        var detail = open(5);
        var campaign = campaigns.findById(detail.campaign().campaignId()).orElseThrow();

        campaign.setClosesAt(LocalDateTime.now().minusMinutes(1));
        campaigns.saveAndFlush(campaign);

        assertThatThrownBy(
                        () ->
                                service.apply(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        member,
                                        new GroupBuyOrderRequest(
                                                detail.options().getFirst().optionId(), 1)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void cancelMine_afterClosing_rejectsChange() {
        var detail = open(5);

        service.apply(
                clubId,
                detail.campaign().campaignId(),
                member,
                new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));
        status(detail, "CLOSED");

        assertThatThrownBy(() -> service.cancelMine(clubId, detail.campaign().campaignId(), member))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void apply_concurrentLastQuantity_acceptsOnlyOneMember() throws Exception {
        var detail = open(1);
        var request = new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var tasks =
                    List.of(member, another).stream()
                            .map(
                                    key ->
                                            executor.submit(
                                                    () -> {
                                                        ready.countDown();
                                                        start.await(5, TimeUnit.SECONDS);

                                                        try {
                                                            service.apply(
                                                                    clubId,
                                                                    detail.campaign().campaignId(),
                                                                    key,
                                                                    request);

                                                            return true;
                                                        } catch (
                                                                SemoException.ConflictException
                                                                        expected) {
                                                            return false;
                                                        }
                                                    }))
                            .toList();

            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            int successes = 0;

            for (var task : tasks) {
                if (task.get(10, TimeUnit.SECONDS)) {
                    successes++;
                }
            }

            assertThat(successes).isEqualTo(1);
        }
    }

    @Test
    void complete_pendingDistribution_rejectsPrematureSuccess() {
        var detail = open(5);

        service.apply(
                clubId,
                detail.campaign().campaignId(),
                member,
                new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));
        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");

        assertThatThrownBy(() -> status(detail, "COMPLETED"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void distribute_repeatedConfirmation_doesNotDuplicateNotification() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");
        service.distribute(clubId, detail.campaign().campaignId(), order.orderId(), owner);

        long before = notifications.count();

        service.distribute(clubId, detail.campaign().campaignId(), order.orderId(), owner);

        assertThat(notifications.count()).isEqualTo(before);
    }

    @Test
    void cancelCampaign_afterDistribution_rejectsMisleadingCancellation() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");
        service.distribute(clubId, detail.campaign().campaignId(), order.orderId(), owner);

        assertThatThrownBy(
                        () ->
                                service.changeStatus(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        owner,
                                        new GroupBuyStatusRequest("CANCELLED", "중단")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void delegatedViewer_hasReadAccessWithoutManageActions() {
        grant(member, "GROUP_BUY_VIEW");

        assertThat(service.getHome(clubId, member, true, 0).canManage()).isFalse();
    }

    @Test
    void delegatedManager_canCreateCampaign() {
        grant(member, "GROUP_BUY_MANAGE");

        assertThat(
                        service.create(clubId, member, request(new BigDecimal("10.10"), 5))
                                .campaign()
                                .statusCode())
                .isEqualTo("DRAFT");
    }

    @Test
    void delegatedViewer_cannotCreateCampaign() {
        grant(member, "GROUP_BUY_VIEW");

        assertThatThrownBy(
                        () -> service.create(clubId, member, request(new BigDecimal("10.10"), 5)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void closeUncollected_partialDistribution_allowsHonestCampaignCompletion() {
        var detail = open(5);
        var received =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));
        var uncollected =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        another,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");
        service.distribute(clubId, detail.campaign().campaignId(), received.orderId(), owner);
        service.closeUncollected(
                clubId,
                detail.campaign().campaignId(),
                uncollected.orderId(),
                owner,
                new GroupBuyOrderCloseRequest("연락 후 미수령 확정"));

        assertThat(status(detail, "COMPLETED").campaign().statusCode()).isEqualTo("COMPLETED");
    }

    @Test
    void closeUncollected_memberDetail_preservesReasonWithoutFalseReceipt() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");
        service.closeUncollected(
                clubId,
                detail.campaign().campaignId(),
                order.orderId(),
                owner,
                new GroupBuyOrderCloseRequest("  수령 포기 확인  "));

        assertThat(
                        service.getDetail(clubId, detail.campaign().campaignId(), member, false, 0)
                                .myOrder())
                .extracting("statusCode", "closureReason", "distributedAt")
                .containsExactly("UNCOLLECTED", "수령 포기 확인", null);
    }

    @Test
    void closeUncollected_blankReason_rejectsSilentClosure() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");

        assertThatThrownBy(
                        () ->
                                service.closeUncollected(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        order.orderId(),
                                        owner,
                                        new GroupBuyOrderCloseRequest(" ")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void closeUncollected_excessiveReason_rejectsTruncation() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");

        assertThatThrownBy(
                        () ->
                                service.closeUncollected(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        order.orderId(),
                                        owner,
                                        new GroupBuyOrderCloseRequest("가".repeat(501))))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void closeUncollected_beforeDistribution_rejectsPrematureClosure() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");

        assertThatThrownBy(
                        () ->
                                service.closeUncollected(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        order.orderId(),
                                        owner,
                                        new GroupBuyOrderCloseRequest("미수령")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void closeUncollected_alreadyDistributed_rejectsReceiptRewrite() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");
        service.distribute(clubId, detail.campaign().campaignId(), order.orderId(), owner);

        assertThatThrownBy(
                        () ->
                                service.closeUncollected(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        order.orderId(),
                                        owner,
                                        new GroupBuyOrderCloseRequest("미수령")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void closeUncollected_viewer_rejectsManageAction() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");
        grant(member, "GROUP_BUY_VIEW");

        assertThatThrownBy(
                        () ->
                                service.closeUncollected(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        order.orderId(),
                                        member,
                                        new GroupBuyOrderCloseRequest("미수령")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void closeUncollected_featureOff_rejectsOperation() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");
        features.updateClubFeatures(clubId, owner, new UpdateClubFeaturesRequest(List.of()));

        assertThatThrownBy(
                        () ->
                                service.closeUncollected(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        order.orderId(),
                                        owner,
                                        new GroupBuyOrderCloseRequest("미수령")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void closeUncollected_otherCampaign_rejectsForeignOrder() {
        var detail = open(5);
        var foreign = open(5);
        var order =
                service.apply(
                        clubId,
                        foreign.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(foreign.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");

        assertThatThrownBy(
                        () ->
                                service.closeUncollected(
                                        clubId,
                                        detail.campaign().campaignId(),
                                        order.orderId(),
                                        owner,
                                        new GroupBuyOrderCloseRequest("미수령")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void closeUncollected_repeatedRequest_retainsOriginalReasonAndNotification() {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");
        service.closeUncollected(
                clubId,
                detail.campaign().campaignId(),
                order.orderId(),
                owner,
                new GroupBuyOrderCloseRequest("수령 포기 확인"));

        long before = notifications.count();
        var repeated =
                service.closeUncollected(
                        clubId,
                        detail.campaign().campaignId(),
                        order.orderId(),
                        owner,
                        new GroupBuyOrderCloseRequest("변경된 사유"));

        assertThat(
                        List.of(
                                repeated.closureReason(),
                                String.valueOf(notifications.count() - before)))
                .containsExactly("수령 포기 확인", "0");
    }

    @Test
    void closeUncollected_competesWithDistribution_acceptsOnlyOneTerminalResult() throws Exception {
        var detail = open(5);
        var order =
                service.apply(
                        clubId,
                        detail.campaign().campaignId(),
                        member,
                        new GroupBuyOrderRequest(detail.options().getFirst().optionId(), 1));

        status(detail, "CLOSED");
        status(detail, "DISTRIBUTING");

        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var tasks =
                    List.of(true, false).stream()
                            .map(
                                    receive ->
                                            executor.submit(
                                                    () -> {
                                                        ready.countDown();
                                                        start.await(5, TimeUnit.SECONDS);

                                                        try {
                                                            if (receive) {
                                                                service.distribute(
                                                                        clubId,
                                                                        detail.campaign()
                                                                                .campaignId(),
                                                                        order.orderId(),
                                                                        owner);
                                                            } else {
                                                                service.closeUncollected(
                                                                        clubId,
                                                                        detail.campaign()
                                                                                .campaignId(),
                                                                        order.orderId(),
                                                                        owner,
                                                                        new GroupBuyOrderCloseRequest(
                                                                                "미수령"));
                                                            }

                                                            return true;
                                                        } catch (
                                                                SemoException.ConflictException
                                                                        expected) {
                                                            return false;
                                                        }
                                                    }))
                            .toList();

            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            int successes = 0;

            for (var task : tasks) {
                if (task.get(10, TimeUnit.SECONDS)) {
                    successes++;
                }
            }

            assertThat(successes).isEqualTo(1);
        }
    }

    private GroupBuyDetailResponse open(int capacity) {
        var detail = service.create(clubId, owner, request(new BigDecimal("10.10"), capacity));

        return status(detail, "OPEN");
    }

    private GroupBuyDetailResponse status(GroupBuyDetailResponse detail, String status) {
        return service.changeStatus(
                clubId,
                detail.campaign().campaignId(),
                owner,
                new GroupBuyStatusRequest(status, null));
    }

    private GroupBuyCampaignRequest request(BigDecimal price, int capacity) {
        return new GroupBuyCampaignRequest(
                "공용 셔틀콕",
                "신청 수량대로 준비합니다.",
                "운영자 안내 확인",
                "정기모임에서 수령",
                LocalDateTime.now().plusDays(2),
                List.of(new GroupBuyOptionRequest("기본", price, capacity)));
    }

    private void addMember(String key) {
        var user =
                users.saveAndFlush(ProfileUser.builder().userKey(key).displayName("신청 회원").build());
        var membership =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(user.getProfileId())
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        profiles.saveAndFlush(
                ClubProfile.builder()
                        .clubMemberId(membership.getClubMemberId())
                        .displayName("신청 회원")
                        .build());
    }

    private void grant(String key, String permission) {
        var membership =
                members.findByClubIdAndProfileId(
                                clubId, users.findByUserKey(key).orElseThrow().getProfileId())
                        .orElseThrow();
        var position =
                positions.saveAndFlush(
                        ClubPosition.builder()
                                .clubId(clubId)
                                .positionCode(UUID.randomUUID().toString())
                                .displayName("공동구매 운영")
                                .active(true)
                                .build());

        assignments.saveAndFlush(
                ClubMemberPosition.builder()
                        .clubMemberId(membership.getClubMemberId())
                        .clubPositionId(position.getClubPositionId())
                        .build());
        permissions.saveAndFlush(
                ClubPositionPermission.builder()
                        .clubPositionId(position.getClubPositionId())
                        .permissionKey(permission)
                        .build());
    }
}
