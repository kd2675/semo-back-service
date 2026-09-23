package semo.back.service.feature.statistics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.statistics.biz.ClubStatisticsService;
import semo.back.service.feature.statistics.vo.ClubStatisticsResponse;
import semo.back.service.feature.statistics.vo.ClubStatisticsResponse.Comparison;

@SpringBootTest
@ActiveProfiles("test")
@Transactional(transactionManager = "pubTransactionManager")
class ClubStatisticsServiceTest {
    @Autowired ClubStatisticsService service;
    @Autowired ClubService clubs;
    @Autowired ClubMemberRepository members;

    @PersistenceContext(unitName = "pubEntityManager")
    EntityManager em;

    @MockitoBean Clock clock;
    @MockitoBean ClubFeatureService features;
    private Long clubId;
    private Long actorId;
    private Long profileId;

    private static final String OWNER = "statistics-owner";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 9, 10, 8, 0);

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(Instant.parse("2026-09-09T23:00:00Z"), ZoneId.of("Asia/Seoul"));
        when(clock.withZone(any())).thenReturn(fixed);
        when(clock.instant()).thenReturn(fixed.instant());
        when(clock.getZone()).thenReturn(fixed.getZone());
        when(features.getEnabledFeatureKeys(any()))
                .thenReturn(Set.of("SCHEDULE_MANAGE", "ATTENDANCE", "TODO", "FINANCE"));

        clubId =
                clubs.createClub(
                                OWNER,
                                "Owner",
                                new CreateClubRequest(
                                        "Statistics", null, null, "PUBLIC", "APPROVAL", null))
                        .clubId();
        actorId =
                em.createQuery(
                                "select m.clubMemberId from ClubMember m where m.clubId = :id",
                                Long.class)
                        .setParameter("id", clubId)
                        .getSingleResult();
        profileId =
                em.createQuery(
                                "select p.clubProfileId from ClubProfile p where p.clubMemberId = :id",
                                Long.class)
                        .setParameter("id", actorId)
                        .getSingleResult();
    }

    private ClubStatisticsResponse report() {
        em.flush();

        return service.getStatistics(clubId, OWNER, 7, "2026-09-09");
    }

    private <T> T save(T value) {
        em.persist(value);
        em.flush();

        return value;
    }

    private void activity(Long club, Long actor, String date, String status) {
        var log =
                save(
                        ClubActivityLog.builder()
                                .clubId(club)
                                .actorClubMemberId(actor)
                                .actorDisplayName("Actor")
                                .subject("test")
                                .detailText("test")
                                .statusCode(status)
                                .build());

        em.createNativeQuery(
                        "update club_activity_log set create_date = :date where club_activity_log_id = :id")
                .setParameter("date", LocalDateTime.parse(date))
                .setParameter("id", log.getClubActivityLogId())
                .executeUpdate();
    }

    private ClubScheduleEvent event(String start, String end, String status) {
        return save(
                ClubScheduleEvent.builder()
                        .clubId(clubId)
                        .authorClubProfileId(profileId)
                        .title("Event")
                        .categoryKey("REGULAR")
                        .visibilityStatus("PUBLIC")
                        .startAt(LocalDateTime.parse(start))
                        .endAt(end == null ? null : LocalDateTime.parse(end))
                        .eventStatus(status)
                        .participationEnabled(true)
                        .build());
    }

    private void attendance(ClubScheduleEvent event, String rsvp, String status) {
        save(
                ClubEventParticipant.builder()
                        .eventId(event.getEventId())
                        .clubProfileId(profileId)
                        .participationStatus(rsvp)
                        .attendanceStatus(status)
                        .build());
    }

    private void task(String status, LocalDateTime completed, LocalDateTime due) {
        save(
                TodoItem.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(profileId)
                        .todoType("GENERAL")
                        .assignmentMode("DIRECT_ASSIGN")
                        .statusCode(status)
                        .title("Task")
                        .completedAt(completed)
                        .dueAt(due)
                        .build());
    }

    private void payment(
            String currency, String status, String amount, LocalDateTime paid, LocalDateTime due) {
        var obligation =
                save(
                        FinanceObligation.builder()
                                .clubId(clubId)
                                .createdByClubProfileId(profileId)
                                .obligationTypeCode("DUES")
                                .title("Dues")
                                .targetScopeCode("ALL")
                                .amount(new BigDecimal(amount))
                                .currencyCode(currency)
                                .statusCode("OPEN")
                                .dueAt(due)
                                .build());

        save(
                FinancePayment.builder()
                        .clubId(clubId)
                        .clubProfileId(profileId)
                        .financeObligationId(obligation.getFinanceObligationId())
                        .currencyCode(currency)
                        .amount(new BigDecimal(amount))
                        .paymentStatusCode(status)
                        .paidAt(paid)
                        .build());
    }

    @Test
    void period_default_usesCompleteKoreanCalendarDays() {
        assertThat(service.getStatistics(clubId, OWNER, null, null).period())
                .isEqualTo(
                        new ClubStatisticsResponse.Period(
                                30,
                                LocalDate.parse("2026-08-11"),
                                LocalDate.parse("2026-09-09"),
                                LocalDate.parse("2026-07-12"),
                                LocalDate.parse("2026-08-10"),
                                "Asia/Seoul"));
    }

    @Test
    void period_invalidLength_rejectsUnboundedQuery() {
        assertThatThrownBy(() -> service.getStatistics(clubId, OWNER, 365, null))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void period_incompleteToday_rejectsComparison() {
        assertThatThrownBy(() -> service.getStatistics(clubId, OWNER, 7, "2026-09-10"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void period_invalidCalendarDate_rejectsInput() {
        assertThatThrownBy(() -> service.getStatistics(clubId, OWNER, 7, "2026-02-30"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void activity_rangeBoundariesAndRepeatedActor_countsAllMatchingRecordsOncePerActor() {
        for (int i = 0; i < 12; i++) {
            activity(clubId, actorId, "2026-09-03T00:00:00", "SUCCESS");
        }

        activity(clubId, actorId, "2026-09-09T23:59:59", "SUCCESS");
        activity(clubId, actorId, "2026-09-10T00:00:00", "SUCCESS");
        activity(clubId, actorId, "2026-09-02T23:59:59", "SUCCESS");
        activity(clubId, null, "2026-09-04T12:00:00", "FAIL");

        var result = report();

        assertThat(
                        java.util.List.of(
                                result.recordedMembers(),
                                result.successfulActivities(),
                                result.failedActivities()))
                .containsExactly(new Comparison(1, 1), new Comparison(13, 1), new Comparison(1, 0));
    }

    @Test
    void activity_otherClub_isExcluded() {
        Long other =
                clubs.createClub(
                                "statistics-other",
                                "Other",
                                new CreateClubRequest("Other", null, null, "PUBLIC", "OPEN", null))
                        .clubId();

        activity(other, actorId, "2026-09-05T12:00:00", "SUCCESS");

        assertThat(report().successfulActivities()).isEqualTo(new Comparison(0, 0));
    }

    @Test
    void daily_emptyDays_areZeroFilledAndAlignedToPreviousPeriod() {
        activity(clubId, actorId, "2026-08-28T12:00:00", "SUCCESS");

        var daily = report().daily();

        assertThat(daily)
                .hasSize(7)
                .element(1)
                .isEqualTo(
                        new ClubStatisticsResponse.DailyPoint(
                                LocalDate.parse("2026-09-04"), 0, 0, 0, 1));
    }

    @Test
    void membership_joinedAtNotLabel_controlsPeriod() {
        em.createQuery(
                        "update ClubMember m set m.joinedAt = :joined, m.lastActivityAt = :activity where m.clubMemberId = :id")
                .setParameter("joined", LocalDateTime.parse("2026-09-03T00:00:00"))
                .setParameter("activity", LocalDateTime.parse("2020-01-01T00:00:00"))
                .setParameter("id", actorId)
                .executeUpdate();

        var result = report();

        assertThat(java.util.List.of(result.joinedMembers(), result.recordedMembers()))
                .containsExactly(new Comparison(1, 0), new Comparison(0, 0));
    }

    @Test
    void attendance_onlyEndedNoncancelledGoingEntries_areCounted() {
        attendance(event("2026-09-03T09:00:00", null, "OPEN"), "GOING", "PRESENT");
        attendance(event("2026-09-04T09:00:00", null, "OPEN"), "GOING", "LATE");
        attendance(event("2026-09-05T09:00:00", null, "OPEN"), "GOING", null);
        attendance(event("2026-09-05T09:00:00", null, "CANCELLED"), "GOING", "ABSENT");
        attendance(event("2026-09-06T09:00:00", "2026-09-12T09:00:00", "OPEN"), "GOING", "ABSENT");
        attendance(event("2026-09-07T09:00:00", null, "OPEN"), "CANCELED", "ABSENT");

        assertThat(report().attendance())
                .isEqualTo(new ClubStatisticsResponse.Attendance(1, 1, 0, 0, 1));
    }

    @Test
    void tasks_completionPeriodAndCurrentQueue_areSeparate() {
        task("COMPLETED", NOW.minusDays(1), null);
        task("COMPLETED", NOW.minusDays(8), null);
        task("COMPLETED", NOW, null);
        task("CANCELED", NOW.minusDays(1), NOW.minusDays(10));
        task("OPEN", null, NOW.minusSeconds(1));
        task("IN_PROGRESS", null, NOW);

        assertThat(report().tasks())
                .isEqualTo(new ClubStatisticsResponse.Tasks(new Comparison(1, 1), 1, 1, 1));
    }

    @Test
    void finance_currencyStatusDatesAndCurrentQueue_remainDistinct() {
        payment("KRW", "PAID", "10000", NOW.minusDays(1), null);
        payment("KRW", "PAID", "5000", NOW.minusDays(8), null);
        payment("KRW", "PAID", "90000", null, null);
        payment("KRW", "WAIVED", "99000", null, NOW.minusDays(1));
        payment("KRW", "PENDING", "3000", null, NOW.minusSeconds(1));
        payment("USD", "PAID", "12.50", NOW.minusDays(1), null);

        assertThat(report().finance())
                .extracting(
                        row ->
                                java.util.List.of(
                                        row.currency(),
                                        row.collected().stripTrailingZeros(),
                                        row.previousCollected().stripTrailingZeros(),
                                        row.pendingAmount().stripTrailingZeros(),
                                        row.undatedPaidCount()))
                .containsExactly(
                        java.util.List.of(
                                "KRW",
                                new BigDecimal("10000").stripTrailingZeros(),
                                new BigDecimal("5000").stripTrailingZeros(),
                                new BigDecimal("3000").stripTrailingZeros(),
                                1L),
                        java.util.List.of(
                                "USD",
                                new BigDecimal("12.5"),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                0L));
    }

    @Test
    void disabledFeatures_returnUnavailableInsteadOfZero() {
        when(features.getEnabledFeatureKeys(clubId)).thenReturn(Set.of());
        var result = report();

        assertThat(
                        new Object[] {
                            result.schedule(), result.attendance(), result.tasks(), result.finance()
                        })
                .containsOnlyNulls();
    }

    @Test
    void ordinaryMember_cannotReadStatistics() {
        members.findById(actorId).orElseThrow().updateRoleCode("MEMBER");

        assertThatThrownBy(this::report).isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void outsider_cannotReadStatistics() {
        assertThatThrownBy(() -> service.getStatistics(clubId, "statistics-outsider", 7, null))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }
}
