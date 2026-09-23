package semo.back.service.feature.statistics.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

public record ClubStatisticsResponse(
        Long clubId,
        String clubName,
        OffsetDateTime generatedAt,
        Period period,
        Set<String> enabledFeatures,
        Members members,
        Comparison joinedMembers,
        Comparison recordedMembers,
        Comparison successfulActivities,
        Comparison failedActivities,
        List<DailyPoint> daily,
        Schedule schedule,
        Attendance attendance,
        Tasks tasks,
        List<Finance> finance,
        long pendingJoinRequests) {

    public record Period(
            int days,
            LocalDate from,
            LocalDate to,
            LocalDate previousFrom,
            LocalDate previousTo,
            String timezone) {}

    public record Comparison(long current, long previous) {}

    public record Members(
            long active, long dormant, long pending, long other, long activeOperators) {}

    public record DailyPoint(
            LocalDate date,
            long joined,
            long activities,
            long previousJoined,
            long previousActivities) {}

    public record Schedule(Comparison started) {}

    public record Attendance(long present, long late, long absent, long excused, long unmarked) {}

    public record Tasks(Comparison completed, long open, long inProgress, long overdue) {}

    public record Finance(
            String currency,
            BigDecimal collected,
            BigDecimal previousCollected,
            BigDecimal pendingAmount,
            BigDecimal overdueAmount,
            long pendingCount,
            long overdueCount,
            long undatedPaidCount) {}
}
