package semo.back.service.feature.volunteerhours.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class VolunteerHoursContracts {
    private VolunteerHoursContracts() {}

    public enum Action {
        SUBMIT,
        WITHDRAW,
        APPROVE,
        RETURN,
        REVOKE
    }

    public record ClaimRequest(
            @NotBlank @Size(max = 120) String activityTitle,
            @NotBlank @Size(max = 2000) String description,
            @NotBlank String startsAt,
            @NotBlank String endsAt,
            @NotNull @Min(0) @Max(1439) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer breakMinutes,
            @NotBlank @Size(max = 2000) String evidenceText,
            @Size(max = 2000) String evidenceUrl,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long previousClaimId,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record EventRequest(
            @NotBlank String operationKey,
            @NotBlank String actionCode,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long sourceEventId,
            @Size(max = 1000) String note) {}

    public record Claim(
            Long id,
            String activityTitle,
            String description,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            int breakMinutes,
            int recordedMinutes,
            int creditedMinutes,
            String evidenceText,
            String evidenceUrl,
            String statusCode,
            int version,
            Long clubProfileId,
            String memberName,
            boolean mine,
            boolean memberActive,
            Long previousClaimId,
            Long latestSubmissionEventId,
            Long latestApprovalEventId,
            String latestReviewNote,
            LocalDateTime submittedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<String> allowedActions) {}

    public record Event(
            Long id,
            Long claimId,
            Long sourceEventId,
            String actionCode,
            String fromStatusCode,
            String toStatusCode,
            String note,
            String actorName,
            String actorMode,
            String memberName,
            String activityTitle,
            String description,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            int breakMinutes,
            int recordedMinutes,
            String evidenceText,
            String evidenceUrl,
            int creditDeltaMinutes,
            int creditedMinutesAfter,
            int version,
            LocalDateTime createdAt) {}

    public record Home(
            Long clubId,
            String clubName,
            boolean canViewAdmin,
            boolean canManage,
            LocalDateTime serverNow,
            List<Claim> claims,
            boolean hasMore,
            long approvedMinutes,
            long pendingCount,
            long overdueCount) {}

    public record Detail(
            Claim claim,
            List<Event> events,
            boolean hasMoreEvents,
            int eventPage,
            boolean canViewAdmin,
            boolean canManage,
            LocalDateTime serverNow) {}
}
