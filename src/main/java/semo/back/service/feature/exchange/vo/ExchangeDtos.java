package semo.back.service.feature.exchange.vo;

import java.time.LocalDateTime;
import java.util.List;

public final class ExchangeDtos {
    private ExchangeDtos() {}

    public record Page<T>(List<T> items, int page, boolean hasNext) {}

    public record Input(
            String requestKey,
            String title,
            String description,
            String location,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            Long revision) {}

    public record Join(Long targetClubId, String message, Long revision) {}

    public record Command(Long revision, String reason) {}

    public record ClubOption(Long clubId, String name, String region, String clubNumber) {}

    public record Participation(
            Long participationId,
            Long clubId,
            String clubName,
            String direction,
            String status,
            String message,
            String reply,
            long revision,
            boolean canApprove,
            boolean canReject,
            boolean canWithdraw) {}

    public record Item(
            Long exchangeId,
            Long hostClubId,
            String hostClubName,
            String title,
            String description,
            String location,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            String status,
            String cancelReason,
            long revision,
            long confirmedCount,
            boolean host,
            boolean canManage,
            boolean canEdit,
            boolean canApply,
            boolean canInvite,
            boolean canCancel,
            Participation participation) {}

    public record Home(Page<Item> events, boolean canManage) {}

    public record Audit(
            Long auditId,
            String actorClubName,
            String actorName,
            String action,
            String detail,
            LocalDateTime occurredAt) {}
}
