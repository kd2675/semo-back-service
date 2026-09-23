package semo.back.service.feature.marketplace.vo;

import java.time.LocalDateTime;
import java.util.List;

public final class MarketDtos {
    private MarketDtos() {}

    public record Page<T>(List<T> items, int page, boolean hasNext) {}

    public record Policy(String rules, boolean postingEnabled, Long revision) {}

    public record Home(Page<Item> listings, Policy policy, boolean canManage) {}

    public record Item(
            Long itemId,
            String title,
            String description,
            String category,
            String tradeType,
            Long price,
            String conditionLabel,
            String area,
            String sellerName,
            String status,
            boolean hidden,
            String moderationReason,
            Long contentVersion,
            Long revision,
            boolean mine,
            LocalDateTime createdAt) {}

    public record Detail(
            Item item,
            Application myApplication,
            boolean canReadApplications,
            boolean canModerate,
            boolean canEditPhotos) {}

    public record Application(
            Long applicationId,
            Long itemId,
            String applicantName,
            String message,
            String contactHint,
            String status,
            Long acceptedVersion,
            String reservationNote,
            Long revision,
            boolean mine,
            LocalDateTime createdAt) {}

    public record Version(
            Long versionId,
            Long contentVersion,
            String title,
            String description,
            String category,
            String tradeType,
            Long price,
            String conditionLabel,
            String area,
            String reason,
            LocalDateTime createdAt) {}

    public record Audit(
            Long auditId,
            String actorName,
            String action,
            String detail,
            Long contentVersion,
            LocalDateTime createdAt) {}

    public record Report(
            Long reportId,
            Long itemId,
            String category,
            String reason,
            String status,
            String resolution,
            String reviewerName,
            Long revision,
            LocalDateTime createdAt) {}

    public record Input(
            String requestKey,
            String title,
            String description,
            String category,
            String tradeType,
            Long price,
            String conditionLabel,
            String area,
            Long revision,
            String reason) {}

    public record Apply(String requestKey, String message, String contactHint, Long itemRevision) {}

    public record Command(Long revision, Long itemRevision, String reason) {}

    public record ReportInput(String requestKey, String category, String reason) {}

    public record Review(Long revision, String decision, String reason) {}
}
