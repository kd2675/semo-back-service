package semo.back.service.feature.handover.biz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
import semo.back.service.feature.contentread.biz.ClubContentReadService;
import semo.back.service.feature.finance.biz.ClubFinanceOperationsService;
import semo.back.service.feature.handover.biz.support.ClubHandoverReadProjectionService;
import semo.back.service.feature.schedule.biz.ClubScheduleAttendanceService;
import semo.back.service.feature.tournament.biz.TournamentFinanceLinkService;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class HistoricalRecordProjectionIntegrationTest {
    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    @Autowired private ClubHandoverReadProjectionService projection;
    @Autowired private ClubScheduleAttendanceService attendance;
    @Autowired private ClubContentReadService reads;
    @Autowired private ClubFinanceOperationsService finance;
    @Autowired private TournamentFinanceLinkService tournamentFinance;
    private Club club;
    private ProfileUser owner;
    private ClubProfile ownerProfile;
    private ClubOperatingTerm term;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        club =
                save(
                        Club.builder()
                                .name("기록 보존 검증")
                                .visibilityStatus("PUBLIC")
                                .membershipPolicy("APPROVAL")
                                .regionScope("NATIONWIDE")
                                .regionLabel("전국")
                                .active(true)
                                .build());
        owner = user("운영자");
        ownerProfile = member(owner, "OWNER");

        for (String key : List.of("SCHEDULE_MANAGE", "ATTENDANCE", "FINANCE")) {
            if (em.find(FeatureCatalog.class, key) == null) {
                save(
                        FeatureCatalog.builder()
                                .featureKey(key)
                                .displayName(key)
                                .iconName("check")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .build());
            }

            save(
                    ClubFeature.builder()
                            .clubId(club.getClubId())
                            .featureKey(key)
                            .enabled(true)
                            .sortOrder(10)
                            .build());
        }

        term =
                save(
                        ClubOperatingTerm.builder()
                                .clubId(club.getClubId())
                                .termName("운영 임기")
                                .termType("CUSTOM")
                                .startDate(today.minusDays(30))
                                .endDate(today)
                                .statusCode("ACTIVE")
                                .createdByClubProfileId(ownerProfile.getClubProfileId())
                                .build());
    }

    @Test
    void termMetrics_voidedExpense_excludesItFromTotal() {
        expense("50000");
        expense("20000").voidExpense(ownerProfile.getClubProfileId(), today.atTime(12, 0), "중복 입력");
        em.flush();

        assertThat(projection.loadTermMetrics(club.getClubId(), term).financeExpenseAmount())
                .isEqualByComparingTo("50000");
    }

    @Test
    void termMetrics_closedTerm_preservesValuesAfterOriginalRecordsChange() {
        var event = event("지난 행사", -1);
        var expense = expense("50000");
        var recordedAt = today.atTime(12, 0);

        projection.captureTermMetrics(club.getClubId(), term, recordedAt);
        term.close(ownerProfile.getClubProfileId(), recordedAt);
        em.flush();
        em.remove(event);
        expense.voidExpense(ownerProfile.getClubProfileId(), recordedAt.plusHours(1), "원본 정정");
        em.flush();

        Long termId = term.getClubOperatingTermId();

        em.clear();

        var result =
                projection.loadTermMetrics(
                        club.getClubId(), em.find(ClubOperatingTerm.class, termId));

        assertThat(
                        List.of(
                                result.scheduleCount(),
                                result.financeExpenseAmount().stripTrailingZeros(),
                                result.snapshotSource(),
                                result.recordedAt()))
                .containsExactly(
                        1, new BigDecimal("50000").stripTrailingZeros(), "TERM_CLOSE", recordedAt);
    }

    @Test
    void termMetrics_repeatedCapture_doesNotRewriteConfirmedSnapshot() {
        expense("50000");
        projection.captureTermMetrics(club.getClubId(), term, today.atTime(12, 0));
        expense("30000");
        projection.captureTermMetrics(club.getClubId(), term, today.atTime(13, 0));
        term.close(ownerProfile.getClubProfileId(), today.atTime(13, 0));

        assertThat(projection.loadTermMetrics(club.getClubId(), term).financeExpenseAmount())
                .isEqualByComparingTo("50000");
    }

    @Test
    void termMetrics_oldClosedTermWithoutSnapshot_reportsMissingInsteadOfInventingZero() {
        term.close(ownerProfile.getClubProfileId(), today.atTime(12, 0));

        assertThat(projection.loadTermMetrics(club.getClubId(), term).snapshotSource())
                .isEqualTo("MISSING");
    }

    @Test
    void attendance_dormantMember_preservesHistoricalRosterAndSummary() {
        var profile = member(user("이전 참석자"), "MEMBER");
        var event = event("출석 확인", -1);

        save(
                ClubEventParticipant.builder()
                        .eventId(event.getEventId())
                        .clubProfileId(profile.getClubProfileId())
                        .participationStatus("GOING")
                        .attendanceStatus("PRESENT")
                        .checkedInAt(today.minusDays(1).atTime(10, 0))
                        .verifiedByClubProfileId(ownerProfile.getClubProfileId())
                        .attendanceNote("현장 확인")
                        .build());
        dormant(profile);

        var result =
                attendance.getEventAttendance(
                        club.getClubId(), event.getEventId(), owner.getUserKey());
        var historical =
                result.members().stream()
                        .filter(row -> row.clubProfileId().equals(profile.getClubProfileId()))
                        .findFirst()
                        .orElseThrow();

        assertThat(
                        List.of(
                                result.summary().presentCount(),
                                historical.displayName(),
                                historical.membershipStatus(),
                                historical.canUpdateAttendance(),
                                historical.attendanceNote()))
                .containsExactly(1, "이전 참석자", "DORMANT", false, "현장 확인");
    }

    @Test
    void reads_dormantReader_preservesCountAndDoesNotReduceActiveUnreadCount() {
        var reader = user("읽은 회원");
        var profile = member(reader, "MEMBER");
        var item =
                save(
                        ClubBoardItem.builder()
                                .clubId(club.getClubId())
                                .contentType("NOTICE")
                                .contentId(1L)
                                .build());

        reads.recordBoardItemRead(club.getClubId(), item.getBoardItemId(), reader.getUserKey());
        dormant(profile);

        var result =
                reads.getBoardItemReadStatus(
                        club.getClubId(), item.getBoardItemId(), owner.getUserKey());

        assertThat(
                        List.of(
                                reads.getBoardReadCounts(List.of(item.getBoardItemId()))
                                        .get(item.getBoardItemId()),
                                result.readCount(),
                                result.unreadCount(),
                                result.readers().getFirst().membershipStatus()))
                .containsExactly(1, 1, 1, "DORMANT");
    }

    @Test
    void attendanceSummary_manyEvents_returnsNextAndOnlyThreeRecentEvents() {
        for (int days : List.of(-5, -4, -3, -2, -1, 1, 2, 3)) {
            event("행사 " + days, days);
        }

        var result = attendance.getAttendanceSummary(club.getClubId(), owner.getUserKey());

        assertThat(
                        List.of(
                                result.nextEvent().title(),
                                result.recentEvents().stream().map(row -> row.title()).toList()))
                .containsExactly("행사 1", List.of("행사 -1", "행사 -2", "행사 -3"));
    }

    @Test
    void tournamentFee_closedPeriod_rejectsReopeningWaivedPayment() {
        var period = period();
        var payment = tournamentPayment(period);

        period.close(ownerProfile.getClubProfileId(), today.atTime(12, 0), BigDecimal.ZERO);
        em.flush();

        assertThatThrownBy(
                        () ->
                                tournamentFinance.ensureTournamentFeePayment(
                                        tournament(),
                                        application(payment),
                                        ownerProfile.getClubProfileId()))
                .isInstanceOf(SemoException.ValidationException.class)
                .hasMessageContaining("마감된 재정 기간");
    }

    @Test
    void tournamentFee_openPeriod_reusesPaymentInsteadOfDuplicatingCharge() {
        var payment = tournamentPayment(period());
        var paymentId =
                tournamentFinance.ensureTournamentFeePayment(
                        tournament(), application(payment), ownerProfile.getClubProfileId());

        assertThat(
                        List.of(
                                paymentId,
                                payment.getPaymentStatusCode(),
                                em.find(FinanceObligation.class, payment.getFinanceObligationId())
                                        .getStatusCode()))
                .containsExactly(payment.getFinancePaymentId(), "PENDING", "OPEN");
    }

    @Test
    void writablePeriod_closedDateRange_rejectsNewUnassignedTransaction() {
        var period = period();

        period.close(ownerProfile.getClubProfileId(), today.atTime(12, 0), BigDecimal.ZERO);
        em.flush();

        assertThatThrownBy(() -> finance.resolveWritablePeriod(club.getClubId(), null, today))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    private FinancePeriod period() {
        return save(
                FinancePeriod.builder()
                        .clubId(club.getClubId())
                        .createdByClubProfileId(ownerProfile.getClubProfileId())
                        .title("재정 기간")
                        .startDate(today.minusDays(30))
                        .endDate(today)
                        .statusCode("OPEN")
                        .openingBalance(BigDecimal.ZERO)
                        .build());
    }

    private FinancePayment tournamentPayment(FinancePeriod period) {
        var obligation =
                save(
                        FinanceObligation.builder()
                                .clubId(club.getClubId())
                                .financePeriodId(period.getFinancePeriodId())
                                .title("참가비")
                                .obligationTypeCode("TOURNAMENT_FEE")
                                .targetScopeCode("SELECTED_MEMBERS")
                                .amount(BigDecimal.TEN)
                                .currencyCode("KRW")
                                .dueAt(today.atTime(23, 59))
                                .statusCode("CLOSED")
                                .build());

        return save(
                FinancePayment.builder()
                        .clubId(club.getClubId())
                        .clubProfileId(ownerProfile.getClubProfileId())
                        .financeObligationId(obligation.getFinanceObligationId())
                        .amount(BigDecimal.TEN)
                        .currencyCode("KRW")
                        .paymentStatusCode("WAIVED")
                        .build());
    }

    private TournamentRecord tournament() {
        return TournamentRecord.builder()
                .clubId(club.getClubId())
                .feeRequired(true)
                .feeAmount(10)
                .feeCurrencyCode("KRW")
                .build();
    }

    private TournamentApplication application(FinancePayment payment) {
        return TournamentApplication.builder()
                .financePaymentId(payment.getFinancePaymentId())
                .clubProfileId(ownerProfile.getClubProfileId())
                .build();
    }

    private FinanceExpense expense(String amount) {
        return save(
                FinanceExpense.builder()
                        .clubId(club.getClubId())
                        .enteredByClubProfileId(ownerProfile.getClubProfileId())
                        .expenseTypeCode("DIRECT_EXPENSE")
                        .categoryCode("OTHER")
                        .title("운영 지출")
                        .amount(new BigDecimal(amount))
                        .currencyCode("KRW")
                        .spentAt(today.atTime(10, 0))
                        .build());
    }

    private ClubScheduleEvent event(String title, int days) {
        return save(
                ClubScheduleEvent.builder()
                        .clubId(club.getClubId())
                        .authorClubProfileId(ownerProfile.getClubProfileId())
                        .title(title)
                        .categoryKey("OTHER")
                        .startAt(today.plusDays(days).atTime(10, 0))
                        .participationEnabled(true)
                        .eventStatus("ACTIVE")
                        .visibilityStatus("PUBLIC")
                        .build());
    }

    private void dormant(ClubProfile profile) {
        em.find(ClubMember.class, profile.getClubMemberId()).updateMembershipStatus("DORMANT");
        em.flush();
    }

    private ProfileUser user(String name) {
        return save(
                ProfileUser.builder()
                        .userKey(UUID.randomUUID().toString())
                        .displayName(name)
                        .build());
    }

    private ClubProfile member(ProfileUser user, String role) {
        var membership =
                save(
                        ClubMember.builder()
                                .clubId(club.getClubId())
                                .profileId(user.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        return save(
                ClubProfile.builder()
                        .clubMemberId(membership.getClubMemberId())
                        .displayName(user.getDisplayName())
                        .build());
    }

    private <T> T save(T value) {
        em.persist(value);
        em.flush();

        return value;
    }
}
