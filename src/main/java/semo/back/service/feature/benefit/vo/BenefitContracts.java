package semo.back.service.feature.benefit.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class BenefitContracts {
    private BenefitContracts() {}

    public enum Action {
        ISSUE,
        REDEEM,
        CANCEL_ISSUANCE,
        REVERSE_REDEMPTION,
        PAUSE_ISSUANCE,
        RESUME_ISSUANCE,
        EXPIRE_ISSUANCES,
        CLOSE_BENEFIT
    }

    public record BenefitRequest(
            @NotBlank @Size(max = 120) String title,
            @NotBlank @Size(max = 2000) String description,
            @NotBlank @Size(max = 2000) String redemptionInstructions,
            @NotBlank String startsOn,
            @NotBlank String endsOn,
            @NotNull @Min(1) @Max(1000000) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer totalQuantity,
            @NotNull @Min(1) @Max(100) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer perMemberLimit,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record EventRequest(
            @NotBlank String operationKey,
            @NotBlank String actionCode,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long issuanceId,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long redemptionEventId,
            @Size(max = 1000) String note) {}

    public record Benefit(
            Long id,
            String title,
            String description,
            String redemptionInstructions,
            LocalDate startsOn,
            LocalDate endsOn,
            int totalQuantity,
            int perMemberLimit,
            String statusCode,
            int version,
            long committedQuantity,
            long issuedCount,
            long redeemedCount,
            long expiredCount,
            long remainingQuantity,
            long myCommittedCount,
            long myRemainingCount,
            boolean mine,
            List<String> allowedActions) {}

    public record Issuance(
            Long id,
            Long clubProfileId,
            String memberName,
            boolean mine,
            boolean memberActive,
            String note,
            String statusCode,
            Long redemptionEventId,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<String> allowedActions) {}

    public record Event(
            Long id,
            Long benefitId,
            Long issuanceId,
            Long sourceEventId,
            String actionCode,
            String fromStatusCode,
            String toStatusCode,
            String note,
            String actorName,
            String actorMode,
            String memberName,
            int version,
            LocalDateTime createdAt) {}

    public record Home(
            Long clubId,
            String clubName,
            boolean canViewAdmin,
            boolean canManage,
            LocalDate serverToday,
            List<Benefit> benefits,
            boolean hasMore,
            long pendingCount,
            long overdueCount) {}

    public record Detail(
            Benefit benefit,
            List<Issuance> issuances,
            List<Event> events,
            boolean hasMoreIssuances,
            boolean hasMoreEvents,
            int issuancePage,
            int eventPage,
            boolean canViewAdmin,
            boolean canManage,
            LocalDate serverToday) {}
}
