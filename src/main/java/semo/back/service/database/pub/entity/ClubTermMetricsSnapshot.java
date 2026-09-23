package semo.back.service.database.pub.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "club_term_metrics_snapshot")
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClubTermMetricsSnapshot {
    @Id
    @Column(name = "club_operating_term_id", updatable = false)
    private Long clubOperatingTermId;

    @Column(name = "todo_count", nullable = false, updatable = false)
    private int todoCount;

    @Column(name = "schedule_count", nullable = false, updatable = false)
    private int scheduleCount;

    @Column(name = "tournament_count", nullable = false, updatable = false)
    private int tournamentCount;

    @Column(name = "finance_obligation_count", nullable = false, updatable = false)
    private int financeObligationCount;

    @Column(name = "finance_request_count", nullable = false, updatable = false)
    private int financeRequestCount;

    @Column(
            name = "finance_expense_amount",
            nullable = false,
            precision = 20,
            scale = 2,
            updatable = false)
    private BigDecimal financeExpenseAmount;

    @Column(name = "currency_code", nullable = false, length = 3, updatable = false)
    private String currencyCode;

    @Column(name = "snapshot_source", nullable = false, length = 20, updatable = false)
    private String snapshotSource;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private LocalDateTime recordedAt;

    @Column(name = "criteria_version", nullable = false, updatable = false)
    private int criteriaVersion;
}
