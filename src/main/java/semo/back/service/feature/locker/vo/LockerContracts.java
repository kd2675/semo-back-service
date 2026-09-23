package semo.back.service.feature.locker.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class LockerContracts {
    private LockerContracts() {}

    public enum Action {
        OFFER,
        CANCEL_REQUEST,
        REJECT_REQUEST,
        ACCEPT,
        DECLINE,
        CANCEL_OFFER,
        EXPIRE_OFFER,
        REQUEST_RENEWAL,
        APPROVE_RENEWAL,
        REJECT_RENEWAL,
        REQUEST_RETURN,
        CONFIRM_EMPTY
    }

    public record ResourceRequest(
            @NotBlank @Size(max = 80) String resourceLabel,
            @Size(max = 200) String location,
            @Size(max = 2000) String description,
            @NotBlank @Size(max = 2000) String pickupInstructions,
            @NotNull @JsonDeserialize(using = StrictBooleanDeserializer.class) Boolean active,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record RequestRequest(
            @NotBlank String operationKey, @NotBlank @Size(max = 1000) String note) {}

    public record EventRequest(
            @NotBlank String operationKey,
            @NotBlank String actionCode,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion,
            @NotNull @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long sourceEventId,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long resourceId,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedResourceVersion,
            String proposedEndsOn,
            String requestedEndsOn,
            @NotBlank @Size(max = 1000) String note) {}

    public record Resource(
            Long id,
            String resourceLabel,
            String location,
            String description,
            String pickupInstructions,
            boolean active,
            int version,
            String occupancyStatus,
            List<String> allowedActions) {}

    public record Allocation(
            Long id,
            Long clubProfileId,
            String memberName,
            boolean mine,
            boolean memberActive,
            String statusCode,
            int version,
            String requestNote,
            LocalDateTime queuedAt,
            Long queuePosition,
            Long resourceId,
            String resourceLabel,
            String location,
            String pickupInstructions,
            LocalDateTime offerDueAt,
            LocalDate proposedEndsOn,
            LocalDateTime assignedAt,
            LocalDate endsOn,
            LocalDate requestedEndsOn,
            Long requestEventId,
            Long latestOfferEventId,
            Long latestTermEventId,
            Long latestRenewalRequestEventId,
            Long latestReturnRequestEventId,
            String latestReviewNote,
            boolean offerExpired,
            boolean assignmentOverdue,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<String> allowedActions) {}

    public record Event(
            Long id,
            Long allocationId,
            Long resourceId,
            Long sourceEventId,
            String actionCode,
            String fromStatusCode,
            String toStatusCode,
            String note,
            String actorName,
            String actorMode,
            String memberName,
            String resourceLabel,
            String location,
            String description,
            String pickupInstructions,
            Boolean resourceActive,
            Integer resourceVersion,
            LocalDateTime queuedAt,
            LocalDateTime offerDueAt,
            LocalDate proposedEndsOn,
            LocalDateTime assignedAt,
            LocalDate beforeEndsOn,
            LocalDate afterEndsOn,
            LocalDate beforeRequestedEndsOn,
            LocalDate afterRequestedEndsOn,
            int version,
            LocalDateTime createdAt) {}

    public record Home(
            Long clubId,
            String clubName,
            boolean canViewAdmin,
            boolean canManage,
            LocalDateTime serverNow,
            List<Resource> resources,
            boolean hasMoreResources,
            List<Allocation> allocations,
            boolean hasMoreAllocations,
            Allocation currentAllocation,
            long pendingCount,
            long overdueCount,
            boolean canRequest) {}

    public record Detail(
            Allocation allocation,
            List<Event> events,
            boolean hasMoreEvents,
            int eventPage,
            boolean canViewAdmin,
            boolean canManage,
            LocalDateTime serverNow,
            long waitingCount) {}

    public record ResourceDetail(
            Resource resource,
            List<Event> events,
            boolean hasMoreEvents,
            int eventPage,
            boolean canManage,
            LocalDateTime serverNow) {}
}
