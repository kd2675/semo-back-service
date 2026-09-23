package semo.back.service.feature.decision.vo;

public record DecisionFollowUpSummaryResponse(
        long totalCount, long completedCount, long overdueCount) {}
