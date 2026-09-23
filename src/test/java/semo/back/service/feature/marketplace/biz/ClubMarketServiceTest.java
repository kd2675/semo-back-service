package semo.back.service.feature.marketplace.biz;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.marketplace.vo.MarketDtos.*;
import semo.back.service.feature.publiccontent.biz.ClubPublicContentService;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:market_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:market_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "spring.jpa.show-sql=false",
            "logging.level.org.hibernate.SQL=WARN"
        })
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClubMarketServiceTest {
    @Autowired ClubMarketService service;
    @Autowired MarketAccessPolicy policy;
    @Autowired ClubAccessResolver access;
    @Autowired ClubRepository clubs;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ProfileUserRepository users;
    @Autowired ClubFeatureRepository features;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired MarketItemRepository items;
    @Autowired MarketApplicationRepository applications;
    @Autowired MarketReportRepository reports;
    @Autowired MarketAuditRepository audits;
    @Autowired ClubPublicContentService feed;
    @Autowired ClubNotificationRepository notifications;

    @Autowired
    @Qualifier("pubTransactionManager")
    PlatformTransactionManager manager;

    Long club, other, buyerProfile;
    String owner, seller, buyer, second, stranger;
    TransactionTemplate tx;

    @BeforeEach
    void setup() {
        tx = new TransactionTemplate(manager);
        tx.executeWithoutResult(
                s -> {
                    seedFeatureCatalogs(catalog);

                    String suffix = UUID.randomUUID().toString();

                    owner = "owner" + suffix;
                    seller = "seller" + suffix;
                    buyer = "buyer" + suffix;
                    second = "second" + suffix;
                    stranger = "stranger" + suffix;
                    club = newClub();
                    other = newClub();
                    join(club, owner, "OWNER");
                    join(club, seller, "MEMBER");
                    buyerProfile = join(club, buyer, "MEMBER");
                    join(club, second, "MEMBER");
                    join(other, stranger, "OWNER");
                });
    }

    Long newClub() {
        var c =
                clubs.saveAndFlush(
                        Club.builder()
                                .name("장터 검증")
                                .active(true)
                                .visibilityStatus("PUBLIC")
                                .membershipPolicy("OPEN")
                                .regionScope("NATIONWIDE")
                                .regionLabel("전국")
                                .build());

        features.saveAndFlush(
                ClubFeature.builder()
                        .clubId(c.getClubId())
                        .featureKey("MEMBER_MARKET")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        return c.getClubId();
    }

    Long join(Long club, String key, String role) {
        var u = users.saveAndFlush(ProfileUser.builder().userKey(key).displayName(key).build());
        var m =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(club)
                                .profileId(u.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        return profiles.saveAndFlush(
                        ClubProfile.builder()
                                .clubMemberId(m.getClubMemberId())
                                .displayName(key)
                                .build())
                .getClubProfileId();
    }

    @Test
    void review_resolvesClubProfileToAccountAndLinksPrivateReportList() {
        String reporter = "reporter" + UUID.randomUUID();

        tx.executeWithoutResult(
                s -> {
                    users.saveAndFlush(
                            ProfileUser.builder()
                                    .userKey("unjoined" + UUID.randomUUID())
                                    .displayName("미가입 계정")
                                    .build());
                    join(club, reporter, "MEMBER");
                });

        var d = create();
        var r =
                service.report(
                        club,
                        d.item().itemId(),
                        reporter,
                        new ReportInput(UUID.randomUUID().toString(), "OTHER", "검토 요청"));

        service.review(club, r.reportId(), owner, new Review(r.revision(), "HIDE", "운영 검토 결과"));
        tx.executeWithoutResult(
                s -> {
                    var profile =
                            users.findAll().stream()
                                    .filter(u -> reporter.equals(u.getUserKey()))
                                    .findFirst()
                                    .orElseThrow();

                    assertThat(
                                    notifications.findFeed(
                                            profile.getProfileId(),
                                            false,
                                            null,
                                            org.springframework.data.domain.PageRequest.of(0, 20)))
                            .anySatisfy(
                                    n ->
                                            assertThat(n.getTargetPath())
                                                    .isEqualTo(
                                                            "/clubs/"
                                                                    + club
                                                                    + "/more/marketplace?view=REPORTS"));
                });
    }

    Input input() {
        return new Input(
                UUID.randomUUID().toString(),
                "테니스 라켓",
                "손잡이 사용감 있음",
                "SPORTS",
                "SALE",
                30000L,
                "그립 교체 필요",
                "모임 장소",
                null,
                "");
    }

    Detail create() {
        return service.create(club, seller, input());
    }

    Detail apply(Detail d, String key) {
        return service.apply(
                club,
                d.item().itemId(),
                key,
                new Apply(UUID.randomUUID().toString(), "신청합니다", "비공개 연락처", d.item().revision()));
    }

    Command command(Detail d, Application a, String reason) {
        return new Command(a.revision(), d.item().revision(), reason);
    }

    Detail action(Detail d, Application a, String key, String action, String reason) {
        return service.applicationAction(
                club, d.item().itemId(), a.applicationId(), key, action, command(d, a, reason));
    }

    Detail reserve(Detail d, Application a) {
        return action(d, a, seller, "reserve", "토요일 모임 후 전달, 등록자 연락 방법");
    }

    @Test
    void flow_bothPartiesConfirm_preservesCompletedAndClosesOtherApplicants() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        apply(d, second);

        var r = reserve(d, a);
        var current = service.detail(club, d.item().itemId(), buyer, false);

        action(r, current.myApplication(), seller, "handover", "");

        var delivered = service.detail(club, d.item().itemId(), buyer, false);
        var completed = action(delivered, delivered.myApplication(), buyer, "receive", "");

        assertThat(
                        List.of(
                                completed.item().status(),
                                completed.myApplication().status(),
                                service.detail(club, d.item().itemId(), second, false)
                                        .myApplication()
                                        .status()))
                .containsExactly("COMPLETED", "COMPLETED", "NOT_SELECTED");
    }

    @Test
    void apply_otherApplicant_doesNotSeePrivateData() {
        var d = create();

        apply(d, buyer);

        var detail = service.detail(club, d.item().itemId(), second, false);

        assertThat(detail.myApplication()).isNull();
        assertThatThrownBy(() -> service.applications(club, d.item().itemId(), second, false, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void access_otherClub_denied() {
        var d = create();

        assertThatThrownBy(() -> service.detail(other, d.item().itemId(), stranger, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void access_memberAdmin_denied() {
        assertThatThrownBy(() -> service.list(club, buyer, true, "ALL", "ALL", "ALL", "ALL", "", 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void edit_otherMember_denied() {
        var d = create();

        assertThatThrownBy(() -> service.update(club, d.item().itemId(), buyer, input()))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void apply_ownListing_denied() {
        var d = create();

        assertThatThrownBy(() -> apply(d, seller))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void apply_retry_returnsSameApplication() {
        var d = create();
        var in = new Apply(UUID.randomUUID().toString(), "원문", "비공개", d.item().revision());
        var first = service.apply(club, d.item().itemId(), buyer, in);

        assertThat(
                        service.apply(club, d.item().itemId(), buyer, in)
                                .myApplication()
                                .applicationId())
                .isEqualTo(first.myApplication().applicationId());
    }

    @Test
    void create_retry_returnsSameListing() {
        var in = input();
        var d = service.create(club, seller, in);

        assertThat(service.create(club, seller, in).item().itemId()).isEqualTo(d.item().itemId());
    }

    @Test
    void changedTerms_requiresReconfirmationAndKeepsOriginalVersion() {
        var d = create();
        var a = apply(d, buyer).myApplication();
        var changed =
                service.update(
                        club,
                        d.item().itemId(),
                        seller,
                        new Input(
                                null,
                                "제목 변경",
                                "설명 변경",
                                "SPORTS",
                                "SALE",
                                40000L,
                                "사용감",
                                "장소",
                                d.item().revision(),
                                "가격 변경"));
        var mine = service.detail(club, d.item().itemId(), buyer, false);

        assertThat(mine.myApplication().status()).isEqualTo("NEEDS_CONFIRMATION");
        assertThatThrownBy(() -> reserve(changed, mine.myApplication()))
                .isInstanceOf(SemoException.ConflictException.class);

        var confirmed = action(changed, mine.myApplication(), buyer, "reconfirm", "");

        reserve(changed, confirmed.myApplication());

        assertThat(service.versions(club, d.item().itemId(), buyer, false, 0).items())
                .extracting(Version::price)
                .containsExactly(40000L, 30000L);
    }

    @Test
    void reserve_oldScreen_rejected() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        reserve(d, a);

        assertThatThrownBy(() -> reserve(d, a)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void reserve_applicantCannotSelectSelf() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        assertThatThrownBy(() -> action(d, a, buyer, "reserve", "test"))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void reserve_concurrentApplications_onlyOneWins() throws Exception {
        var d = create();
        var a = apply(d, buyer).myApplication();
        var b = apply(d, second).myApplication();
        var start = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<Boolean>> results = new ArrayList<>();

            for (var request : List.of(a, b)) {
                results.add(
                        pool.submit(
                                () -> {
                                    start.await();

                                    try {
                                        reserve(d, request);

                                        return true;
                                    } catch (SemoException.ConflictException expected) {
                                        return false;
                                    }
                                }));
            }

            start.countDown();

            assertThat(
                            List.of(
                                    results.get(0).get(20, TimeUnit.SECONDS),
                                    results.get(1).get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
    }

    @Test
    void cancelReservation_reopensWithoutAutoSelectingOthers() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        apply(d, second);
        reserve(d, a);

        var r = service.detail(club, d.item().itemId(), buyer, false);
        var cancelled = action(r, r.myApplication(), buyer, "cancel", "일정 변경");

        assertThat(
                        List.of(
                                cancelled.item().status(),
                                cancelled.myApplication().status(),
                                service.detail(club, d.item().itemId(), second, false)
                                        .myApplication()
                                        .status()))
                .containsExactly("OPEN", "CANCELLED", "PENDING");
    }

    @Test
    void handover_sellerCannotConfirmReceipt() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        reserve(d, a);

        var r = service.detail(club, d.item().itemId(), buyer, false);

        action(r, r.myApplication(), seller, "handover", "");

        var h = service.detail(club, d.item().itemId(), buyer, false);

        assertThatThrownBy(() -> action(h, h.myApplication(), seller, "receive", ""))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void handover_cancelRequiresRetraction() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        reserve(d, a);

        var r = service.detail(club, d.item().itemId(), buyer, false);

        action(r, r.myApplication(), seller, "handover", "");

        var h = service.detail(club, d.item().itemId(), buyer, false);

        assertThatThrownBy(() -> action(h, h.myApplication(), buyer, "cancel", "변경"))
                .isInstanceOf(SemoException.ConflictException.class);

        action(h, h.myApplication(), seller, "undo-handover", "전달 확인 오입력");

        var undone = service.detail(club, d.item().itemId(), buyer, false);

        assertThat(action(undone, undone.myApplication(), buyer, "cancel", "변경").item().status())
                .isEqualTo("OPEN");
    }

    @Test
    void hide_keepsPartiesHistoryButExcludesOthersAndNewApplications() {
        var d = create();
        var a = apply(d, buyer).myApplication();
        var hidden =
                service.moderate(
                        club,
                        d.item().itemId(),
                        owner,
                        true,
                        new Command(d.item().revision(), null, "검토 중"));

        assertThat(service.detail(club, d.item().itemId(), buyer, false).item().hidden()).isTrue();
        assertThatThrownBy(() -> service.detail(club, d.item().itemId(), second, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(action(hidden, a, buyer, "cancel", "취소").myApplication().status())
                .isEqualTo("CANCELLED");
    }

    @Test
    void report_isPrivateAndReviewPreservesTradeState() {
        var d = create();
        var report =
                service.report(
                        club,
                        d.item().itemId(),
                        buyer,
                        new ReportInput(UUID.randomUUID().toString(), "INACCURATE", "신고자 비공개 내용"));

        service.review(
                club, report.reportId(), owner, new Review(report.revision(), "HIDE", "설명 확인 필요"));

        assertThat(service.reports(club, second, false, "OPEN", 0).items()).isEmpty();
        assertThat(service.detail(club, d.item().itemId(), seller, false).item().status())
                .isEqualTo("OPEN");
    }

    @Test
    void report_duplicateOpenRejected() {
        var d = create();

        service.report(
                club,
                d.item().itemId(),
                buyer,
                new ReportInput(UUID.randomUUID().toString(), "OTHER", "첫 신고"));

        assertThatThrownBy(
                        () ->
                                service.report(
                                        club,
                                        d.item().itemId(),
                                        buyer,
                                        new ReportInput(
                                                UUID.randomUUID().toString(), "OTHER", "중복")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void policy_pausedPreventsCreateButAllowsCancellation() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        service.updatePolicy(club, owner, new Policy("정확한 상태를 적어주세요", false, 0L));

        assertThatThrownBy(this::create).isInstanceOf(SemoException.ConflictException.class);
        assertThat(action(d, a, buyer, "cancel", "취소").myApplication().status())
                .isEqualTo("CANCELLED");
    }

    @Test
    void photos_firstApplicationFreezesPhotoChanges() {
        var d = create();

        apply(d, buyer);

        assertThatThrownBy(
                        () ->
                                tx.executeWithoutResult(
                                        s ->
                                                policy.attach(
                                                        access.requireActiveMember(club, seller),
                                                        d.item().itemId())))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void photos_hiddenUnrelatedMemberCannotDownload() {
        var d = create();

        service.moderate(
                club, d.item().itemId(), owner, true, new Command(d.item().revision(), null, "숨김"));

        assertThatThrownBy(
                        () ->
                                tx.executeWithoutResult(
                                        s ->
                                                policy.viewAttachment(
                                                        access.requireActiveMember(club, buyer),
                                                        d.item().itemId())))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void disabled_blocksApiAndAttachment() {
        var d = create();

        tx.executeWithoutResult(
                s -> {
                    var f =
                            features.findAll().stream()
                                    .filter(
                                            x ->
                                                    x.getClubId().equals(club)
                                                            && x.getFeatureKey()
                                                                    .equals("MEMBER_MARKET"))
                                    .findFirst()
                                    .orElseThrow();

                    org.springframework.test.util.ReflectionTestUtils.setField(f, "enabled", false);
                    features.saveAndFlush(f);
                });

        assertThatThrownBy(() -> service.detail(club, d.item().itemId(), seller, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void departedApplicant_cannotBeReserved() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        tx.executeWithoutResult(
                s -> {
                    var p = profiles.findById(buyerProfile).orElseThrow();
                    var m = members.findById(p.getClubMemberId()).orElseThrow();

                    org.springframework.test.util.ReflectionTestUtils.setField(
                            m, "membershipStatus", "LEFT");
                    members.saveAndFlush(m);
                });

        assertThatThrownBy(() -> reserve(d, a)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void board_marketplaceIsDiscoverableWithoutPrivateApplicationFields() {
        var d = create();

        apply(d, buyer);

        var publicItems = feed.board(club, second, "MEMBER_MARKET", "", 0).items();

        assertThat(publicItems).hasSize(1);
        assertThat(publicItems.toString()).doesNotContain("비공개 연락처");
    }

    @Test
    void board_hiddenListingRemovedEvenForSeller() {
        var d = create();

        service.moderate(
                club, d.item().itemId(), owner, true, new Command(d.item().revision(), null, "검토"));

        assertThat(feed.board(club, seller, "MEMBER_MARKET", "", 0).items()).isEmpty();
    }

    @Test
    void history_otherApplicantCannotReadReservationContact() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        apply(d, second);
        reserve(d, a);

        assertThat(service.history(club, d.item().itemId(), second, false, 0).items().toString())
                .doesNotContain("등록자 연락 방법");
    }

    @Test
    void completedItem_cannotReopen() {
        var d = create();
        var a = apply(d, buyer).myApplication();

        reserve(d, a);

        var r = service.detail(club, d.item().itemId(), buyer, false);

        action(r, r.myApplication(), seller, "handover", "");

        var h = service.detail(club, d.item().itemId(), buyer, false);
        var done = action(h, h.myApplication(), buyer, "receive", "");

        assertThatThrownBy(
                        () ->
                                service.itemAction(
                                        club,
                                        d.item().itemId(),
                                        seller,
                                        "reopen",
                                        new Command(done.item().revision(), null, "재판매")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 1000000001L})
    void price_invalidSale_rejected(long price) {
        var in = input();

        assertThatThrownBy(
                        () ->
                                service.create(
                                        club,
                                        seller,
                                        new Input(
                                                in.requestKey(),
                                                in.title(),
                                                in.description(),
                                                in.category(),
                                                "SALE",
                                                price,
                                                in.conditionLabel(),
                                                in.area(),
                                                null,
                                                "")))
                .isInstanceOf(SemoException.ValidationException.class);
    }
}
