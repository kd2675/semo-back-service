package semo.back.service.feature.handover.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ClubTermMetricsResponse(
        int todoCount,
        int scheduleCount,
        int tournamentCount,
        int financeObligationCount,
        int financeRequestCount,
        BigDecimal financeExpenseAmount,
        String currencyCode,
        String snapshotSource,
        LocalDateTime recordedAt,
        int criteriaVersion) {

    public static ClubTermMetricsResponse empty() {
        return new ClubTermMetricsResponse(0, 0, 0, 0, 0, BigDecimal.ZERO, "KRW", "LIVE", null, 1);
    }

    public static ClubTermMetricsResponse missing() {
        return new ClubTermMetricsResponse(
                0, 0, 0, 0, 0, BigDecimal.ZERO, "KRW", "MISSING", null, 1);
    }
}
