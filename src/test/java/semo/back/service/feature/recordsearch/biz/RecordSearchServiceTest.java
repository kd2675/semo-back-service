package semo.back.service.feature.recordsearch.biz;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.recordsearch.vo.RecordSearchContracts.Result;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional(transactionManager = "pubTransactionManager")
class RecordSearchServiceTest {
    @Autowired RecordSearchService service;
    @Autowired ClubService clubs;
    @Autowired ClubAccessResolver access;
    @Autowired ClubFeatureService features;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ProfileUserRepository profiles;

    @PersistenceContext(unitName = "pubEntityManager")
    EntityManager em;

    String owner, member, stranger;
    Long clubId, ownerCp, memberCp;
    LocalDateTime date = LocalDateTime.of(2026, 8, 20, 18, 0);

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalog);
        owner = "search-" + UUID.randomUUID();
        member = owner + "-member";
        stranger = owner + "-stranger";
        profiles.save(ProfileUser.builder().userKey(stranger).displayName("외부인").build());
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "테니스 모임", "테스트", "OTHER", "PUBLIC", "OPEN", null))
                        .clubId();
        features.updateClubFeatures(
                clubId,
                owner,
                new UpdateClubFeaturesRequest(
                        List.of("NOTICE", "SCHEDULE_MANAGE", "DECISION_LOG", "FINANCE")));
        ownerCp = access.requireActiveMember(clubId, owner).clubProfile().getClubProfileId();

        var profile =
                profiles.save(ProfileUser.builder().userKey(member).displayName("회원").build());
        var m =
                ClubMember.builder()
                        .clubId(clubId)
                        .profileId(profile.getProfileId())
                        .roleCode("MEMBER")
                        .membershipStatus("ACTIVE")
                        .build();

        em.persist(m);

        var cp = ClubProfile.builder().clubMemberId(m.getClubMemberId()).displayName("회원").build();

        em.persist(cp);
        em.flush();
        memberCp = cp.getClubProfileId();
    }

    Result search(String user, String q, String kind) {
        em.flush();

        return service.search(user, q, null, kind, null, null, 0);
    }

    ClubNotice notice(String title, String body) {
        var r =
                ClubNotice.builder()
                        .clubId(clubId)
                        .authorClubProfileId(ownerCp)
                        .title(title)
                        .content(body)
                        .publishedAt(date)
                        .sharedToBoard(true)
                        .build();

        em.persist(r);

        return r;
    }

    void event() {
        em.persist(
                ClubScheduleEvent.builder()
                        .clubId(clubId)
                        .authorClubProfileId(ownerCp)
                        .categoryKey("MEETING")
                        .eventStatus("SCHEDULED")
                        .visibilityStatus("MEMBERS")
                        .title("체육관 일정")
                        .description("정산 준비")
                        .startAt(date)
                        .sharedToCalendar(true)
                        .build());
    }

    DecisionRecord decision(String visibility, String status) {
        var r =
                DecisionRecord.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(ownerCp)
                        .recordType("DECISION")
                        .statusCode(status)
                        .visibilityScope(visibility)
                        .title("체육관 결정")
                        .decisionContent("정산 확정")
                        .effectiveDate(date.toLocalDate())
                        .build();

        em.persist(r);

        return r;
    }

    FinanceRequest request(Long cp, String title) {
        var r =
                FinanceRequest.builder()
                        .clubId(clubId)
                        .requesterClubProfileId(cp)
                        .requestTypeCode("SETTLEMENT_REQUEST")
                        .title(title)
                        .amount(BigDecimal.TEN)
                        .currencyCode("KRW")
                        .note("정산 내역")
                        .statusCode("SUBMITTED")
                        .build();

        em.persist(r);

        return r;
    }

    void expense() {
        em.persist(
                FinanceExpense.builder()
                        .clubId(clubId)
                        .enteredByClubProfileId(ownerCp)
                        .expenseTypeCode("ADMIN_EXPENSE")
                        .categoryCode("ETC")
                        .title("체육관 지출")
                        .amount(BigDecimal.TEN)
                        .currencyCode("KRW")
                        .spentAt(date)
                        .note("정산 내역")
                        .build());
    }

    FinanceObligation obligation(Long cp) {
        var r =
                FinanceObligation.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(ownerCp)
                        .obligationTypeCode("FEE")
                        .title("체육관 회비")
                        .targetScopeCode("SELECTED_MEMBERS")
                        .amount(BigDecimal.TEN)
                        .currencyCode("KRW")
                        .statusCode("OPEN")
                        .note("정산 안내")
                        .build();

        em.persist(r);
        em.persist(
                FinancePayment.builder()
                        .clubId(clubId)
                        .clubProfileId(cp)
                        .financeObligationId(r.getFinanceObligationId())
                        .amount(BigDecimal.TEN)
                        .currencyCode("KRW")
                        .paymentStatusCode("PENDING")
                        .build());

        return r;
    }

    @Test
    void combined_allFourKinds_returnsAccessibleRecords() {
        notice("체육관 공지", "정산 안내");

        event();

        decision("MEMBERS", "CONFIRMED");
        request(memberCp, "체육관 정산");

        assertThat(search(member, "체육관 정산", "ALL").items())
                .extracting(i -> i.kind())
                .containsExactlyInAnyOrder("NOTICE", "SCHEDULE", "DECISION", "FINANCE");
    }

    @Test
    void outsider_noMembership_seesNothing() {
        notice("비밀", "내용");

        assertThat(search(stranger, "", "ALL").items()).isEmpty();
    }

    @Test
    void clubFilter_foreignClub_rejected() {
        assertThatThrownBy(() -> service.search(stranger, "", clubId, "ALL", null, null, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void finance_member_seesOnlyOwnRequests() {
        request(ownerCp, "다른 회원 요청");
        request(memberCp, "본인 요청");

        assertThat(search(member, "", "FINANCE").items())
                .extracting(i -> i.title())
                .containsExactly("본인 요청");
    }

    @Test
    void finance_member_cannotSearchOtherRequestBody() {
        request(ownerCp, "비밀 요청");

        assertThat(search(member, "정산", "ALL").items()).isEmpty();
    }

    @Test
    void finance_expenses_hiddenFromMember() {
        expense();

        assertThat(search(member, "", "FINANCE").items()).isEmpty();
    }

    @Test
    void finance_admin_seesExpenses() {
        expense();

        assertThat(search(owner, "", "FINANCE").items())
                .extracting(i -> i.href())
                .allMatch(s -> s.contains("tab=EXPENSES#expense-"))
                .hasSize(1);
    }

    @Test
    void finance_obligation_onlyAssigneeSeesIt() {
        obligation(ownerCp);

        assertThat(search(member, "", "FINANCE").items()).isEmpty();
    }

    @Test
    void finance_obligation_assigneeGetsMemberLink() {
        obligation(memberCp);

        assertThat(search(member, "", "FINANCE").items().getFirst().href())
                .contains("/more/finance?view=due#obligation-");
    }

    @Test
    void finance_obligation_adminGetsDetailLink() {
        obligation(memberCp);

        assertThat(search(owner, "", "FINANCE").items().getFirst().href())
                .contains("/admin/more/finance?tab=BILLING&obligationId=");
    }

    @Test
    void decision_member_draftAndPrivateHidden() {
        decision("MEMBERS", "DRAFT");
        decision("OPERATORS", "CONFIRMED");
        decision("MEMBERS", "ARCHIVED");

        assertThat(search(member, "", "DECISION").items()).isEmpty();
    }

    @Test
    void decision_admin_privateUsesAdminRoute() {
        decision("OPERATORS", "CONFIRMED");

        assertThat(search(owner, "", "DECISION").items().getFirst().href())
                .contains("/admin/more/decisions#decision-");
    }

    @Test
    void decision_deleted_hiddenEvenFromAdmin() {
        decision("MEMBERS", "CONFIRMED").markDeleted(ownerCp, date);

        assertThat(search(owner, "", "DECISION").items()).isEmpty();
    }

    @Test
    void feature_disabled_doesNotBlockOtherSources() {
        notice("공지", "내용");
        decision("MEMBERS", "CONFIRMED");
        features.updateClubFeatures(
                clubId, owner, new UpdateClubFeaturesRequest(List.of("NOTICE")));

        assertThat(search(member, "", "ALL").items())
                .extracting(i -> i.kind())
                .containsExactly("NOTICE");
    }

    @Test
    void membership_left_allSourcesHidden() {
        notice("공지", "내용");

        var m = access.requireActiveMember(clubId, member).membership();

        m.updateMembershipStatus("LEFT");

        assertThat(search(member, "", "ALL").items()).isEmpty();
    }

    @Test
    void text_termsAcrossFields_match() {
        notice("체육관", "정산 안내");

        assertThat(search(member, "테니스 체육관 정산", "NOTICE").items()).hasSize(1);
    }

    @Test
    void text_allTermsRequired_excludesPartial() {
        notice("체육관", "회의");

        assertThat(search(member, "체육관 정산", "NOTICE").items()).isEmpty();
    }

    @Test
    void text_wildcardsAreLiteral() {
        notice("일반공지", "내용");
        notice("100%_정산", "내용");

        assertThat(search(member, "%_", "NOTICE").items())
                .extracting(i -> i.title())
                .containsExactly("100%_정산");
    }

    @Test
    void text_sqlInjection_doesNotMatchAll() {
        notice("일반공지", "내용");

        assertThat(search(member, "' OR 1=1 --", "NOTICE").items()).isEmpty();
    }

    @Test
    void dates_inclusiveEndDate_matchesEvening() {
        notice("공지", "내용");
        em.flush();

        assertThat(
                        service.search(
                                        member,
                                        "",
                                        null,
                                        "NOTICE",
                                        date.toLocalDate(),
                                        date.toLocalDate(),
                                        0)
                                .items())
                .hasSize(1);
    }

    @Test
    void dates_outsideRange_excluded() {
        notice("공지", "내용");
        em.flush();

        assertThat(
                        service.search(
                                        member,
                                        "",
                                        null,
                                        "NOTICE",
                                        date.toLocalDate().plusDays(1),
                                        null,
                                        0)
                                .items())
                .isEmpty();
    }

    @Test
    void paging_equalDates_noDuplicatesOrMissing() {
        for (int i = 0; i < 23; i++) {
            notice("공지" + i, "내용");
        }

        em.flush();

        var first = service.search(member, "", null, "ALL", null, null, 0);
        var second = service.search(member, "", null, "ALL", null, null, 1);

        assertThat(
                        java.util.stream.Stream.concat(
                                        first.items().stream(), second.items().stream())
                                .map(i -> i.key())
                                .distinct()
                                .count())
                .isEqualTo(23);
    }

    @Test
    void paging_moreThanTwenty_hasNext() {
        for (int i = 0; i < 21; i++) {
            notice("공지" + i, "내용");
        }

        assertThat(search(member, "", "ALL").hasNext()).isTrue();
    }

    @Test
    void excerpt_markup_isPlainText() {
        notice("공지", "<b>정산</b><script>alert(1)</script>");

        assertThat(search(member, "정산", "NOTICE").items().getFirst().excerpt())
                .doesNotContain("<", ">");
    }

    private ClubPosition delegate(String permission) {
        var p =
                ClubPosition.builder()
                        .clubId(clubId)
                        .positionCode("QA_" + permission)
                        .displayName("담당자")
                        .active(true)
                        .build();

        em.persist(p);
        em.persist(
                ClubMemberPosition.builder()
                        .clubMemberId(
                                access.requireActiveMember(clubId, member)
                                        .membership()
                                        .getClubMemberId())
                        .clubPositionId(p.getClubPositionId())
                        .build());
        em.persist(
                ClubPositionPermission.builder()
                        .clubPositionId(p.getClubPositionId())
                        .permissionKey(permission)
                        .build());

        return p;
    }

    @Test
    void delegatedFinanceView_canSearchExpense() {
        delegate("FINANCE_VIEW");
        expense();

        assertThat(search(member, "", "FINANCE").items()).hasSize(1);
    }

    @Test
    void delegatedFinanceCreate_withoutView_cannotSearchExpense() {
        delegate("FINANCE_EXPENSE_CREATE");
        expense();

        assertThat(search(member, "", "FINANCE").items()).isEmpty();
    }

    @Test
    void revokedPosition_hidesFinanceAgain() {
        var p = delegate("FINANCE_VIEW");

        expense();
        search(member, "", "FINANCE");
        p.deactivate();

        assertThat(search(member, "", "FINANCE").items()).isEmpty();
    }

    @Test
    void delegatedDecisionView_canSearchPrivate() {
        delegate("DECISION_VIEW");
        decision("OPERATORS", "DRAFT");

        assertThat(search(member, "", "DECISION").items().getFirst().href())
                .contains("/admin/more/decisions");
    }

    @Test
    void notice_deleted_notSearchable() {
        var n = notice("공지", "내용");

        em.flush();
        em.createQuery("update ClubNotice n set n.deleted=true where n.noticeId=:id")
                .setParameter("id", n.getNoticeId())
                .executeUpdate();
        em.clear();

        assertThat(search(member, "", "ALL").items()).isEmpty();
    }

    @Test
    void club_inactive_hidesOptionsAndRecords() {
        notice("공지", "내용");
        em.flush();
        em.createQuery("update Club c set c.active=false where c.clubId=:id")
                .setParameter("id", clubId)
                .executeUpdate();
        em.clear();

        assertThat(search(member, "", "ALL").clubs()).isEmpty();
    }

    @Test
    void multipleClubs_explicitFilter_limitsResults() {
        notice("첫 모임", "내용");

        var second =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "다른 모임", "테스트", "OTHER", "PUBLIC", "OPEN", null))
                        .clubId();

        em.flush();

        assertThat(service.search(owner, "", second, "ALL", null, null, 0).items()).isEmpty();
    }

    @Test
    void request_settlement_adminLinkTargetsCorrectTab() {
        request(memberCp, "정산");

        assertThat(search(owner, "", "FINANCE").items().getFirst().href())
                .contains("tab=SETTLEMENTS#request-");
    }
}
