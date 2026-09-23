package semo.back.service.feature.statistics.biz;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.repository.ClubJoinRequestRepository;
import semo.back.service.database.pub.repository.ClubStatisticsRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.statistics.vo.ClubStatisticsResponse;
import semo.back.service.feature.statistics.vo.ClubStatisticsResponse.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubStatisticsService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService featureService;
    private final ClubStatisticsRepository repository;
    private final ClubJoinRequestRepository joinRepository;
    private final Clock clock;

    /**
     * 완료된 날짜 구간의 모임 운영 통계와 직전 동기간을 비교한다.
     *
     * 처리 규칙: 모임 관리자에게 한국 시간 기준 어제까지의 7·30·90일 구간만 허용하며 활성 기능에 해당하는 지표만 집계한다.
     *
     * 주의: 실시간 오늘 수치와 종료된 일자 통계를 혼합하지 않는다.
     */
    public ClubStatisticsResponse getStatistics(
            Long clubId, String userKey, Integer requestedDays, String requestedEndDate) {
        var access = accessResolver.requireAdmin(clubId, userKey);
        int days = requestedDays == null ? 30 : requestedDays;

        if (!Set.of(7, 30, 90).contains(days)) {
            throw new SemoException.ValidationException("통계 기간은 7일, 30일, 90일 중 선택해주세요.");
        }

        OffsetDateTime generatedAt = OffsetDateTime.now(clock.withZone(SEOUL));
        LocalDate yesterday = generatedAt.toLocalDate().minusDays(1);
        LocalDate end;

        try {
            end = requestedEndDate == null ? yesterday : LocalDate.parse(requestedEndDate);
        } catch (DateTimeParseException exception) {
            throw new SemoException.ValidationException("기준일은 YYYY-MM-DD 형식이어야 합니다.");
        }

        if (end.isAfter(yesterday) || end.isBefore(LocalDate.of(1900, 1, 1))) {
            throw new SemoException.ValidationException("통계 기준일은 1900년 이후부터 어제까지 선택할 수 있습니다.");
        }

        LocalDate start = end.minusDays(days - 1L);
        LocalDate previousStart = start.minusDays(days);
        LocalDateTime from = previousStart.atStartOfDay(),
                split = start.atStartOfDay(),
                to = end.plusDays(1).atStartOfDay();
        LocalDateTime now = generatedAt.toLocalDateTime();
        Set<String> enabled = featureService.getEnabledFeatureKeys(clubId);
        var memberRows = repository.members(clubId);
        long active = memberCount(memberRows, "ACTIVE"),
                dormant = memberCount(memberRows, "DORMANT"),
                pending = memberCount(memberRows, "PENDING");
        Members members =
                new Members(
                        active,
                        dormant,
                        pending,
                        memberRows.stream()
                                        .mapToLong(ClubStatisticsRepository.MemberRow::getCount)
                                        .sum()
                                - active
                                - dormant
                                - pending,
                        memberRows.stream()
                                .filter(
                                        row ->
                                                "ACTIVE".equals(row.getStatus())
                                                        && Set.of("OWNER", "ADMIN")
                                                                .contains(row.getRole()))
                                .mapToLong(ClubStatisticsRepository.MemberRow::getCount)
                                .sum());
        var activity = repository.activity(clubId, from, split, to);
        Map<LocalDate, Long> joins = days(repository.joins(clubId, from, to));
        Map<LocalDate, Long> activityDays = days(repository.activityDays(clubId, from, to));
        List<DailyPoint> daily = new ArrayList<>(days);

        for (int i = 0; i < days; i++) {
            LocalDate date = start.plusDays(i), previous = previousStart.plusDays(i);

            daily.add(
                    new DailyPoint(
                            date,
                            joins.getOrDefault(date, 0L),
                            activityDays.getOrDefault(date, 0L),
                            joins.getOrDefault(previous, 0L),
                            activityDays.getOrDefault(previous, 0L)));
        }

        Schedule schedule = null;

        if (enabled.contains("SCHEDULE_MANAGE")) {
            var row = repository.schedule(clubId, from, split, to);

            schedule = new Schedule(new Comparison(row.getCurrent(), row.getPrevious()));
        }

        Attendance attendance = null;

        if (enabled.contains("ATTENDANCE") && schedule != null) {
            var rows = repository.attendance(clubId, split, to);
            Map<String, Long> counts =
                    rows.stream()
                            .collect(
                                    Collectors.toMap(
                                            ClubStatisticsRepository.AttendanceRow::getStatus,
                                            ClubStatisticsRepository.AttendanceRow::getCount));
            long marked =
                    counts.getOrDefault("PRESENT", 0L)
                            + counts.getOrDefault("LATE", 0L)
                            + counts.getOrDefault("ABSENT", 0L)
                            + counts.getOrDefault("EXCUSED", 0L);

            attendance =
                    new Attendance(
                            counts.getOrDefault("PRESENT", 0L),
                            counts.getOrDefault("LATE", 0L),
                            counts.getOrDefault("ABSENT", 0L),
                            counts.getOrDefault("EXCUSED", 0L),
                            rows.stream()
                                            .mapToLong(
                                                    ClubStatisticsRepository.AttendanceRow
                                                            ::getCount)
                                            .sum()
                                    - marked);
        }

        Tasks tasks = null;

        if (enabled.contains("TODO")) {
            var row = repository.tasks(clubId, from, split, to, now);

            tasks =
                    new Tasks(
                            new Comparison(row.getCompleted(), row.getPreviousCompleted()),
                            row.getOpen(),
                            row.getInProgress(),
                            row.getOverdue());
        }

        List<Finance> finance =
                enabled.contains("FINANCE")
                        ? repository.finance(clubId, from, split, to, now).stream()
                                .map(
                                        row ->
                                                new Finance(
                                                        row.getCurrency(),
                                                        row.getCollected(),
                                                        row.getPreviousCollected(),
                                                        row.getPendingAmount(),
                                                        row.getOverdueAmount(),
                                                        row.getPendingCount(),
                                                        row.getOverdueCount(),
                                                        row.getUndatedPaidCount()))
                                .toList()
                        : null;

        return new ClubStatisticsResponse(
                clubId,
                access.club().getName(),
                generatedAt,
                new Period(days, start, end, previousStart, start.minusDays(1), SEOUL.getId()),
                enabled,
                members,
                new Comparison(
                        daily.stream().mapToLong(DailyPoint::joined).sum(),
                        daily.stream().mapToLong(DailyPoint::previousJoined).sum()),
                new Comparison(activity.getCurrentActors(), activity.getPreviousActors()),
                new Comparison(activity.getCurrentSuccess(), activity.getPreviousSuccess()),
                new Comparison(activity.getCurrentFailures(), activity.getPreviousFailures()),
                List.copyOf(daily),
                schedule,
                attendance,
                tasks,
                finance,
                joinRepository.countByClubIdAndRequestStatus(clubId, "PENDING"));
    }

    private long memberCount(List<ClubStatisticsRepository.MemberRow> rows, String status) {
        return rows.stream()
                .filter(row -> status.equals(row.getStatus()))
                .mapToLong(ClubStatisticsRepository.MemberRow::getCount)
                .sum();
    }

    private Map<LocalDate, Long> days(List<ClubStatisticsRepository.DayRow> rows) {
        return rows.stream()
                .collect(
                        Collectors.toMap(
                                ClubStatisticsRepository.DayRow::getDay,
                                ClubStatisticsRepository.DayRow::getCount));
    }
}
