package semo.back.service.feature.qualification.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class QualificationContracts {
    private QualificationContracts() {}

    public enum Action {
        SUBMIT,
        WITHDRAW,
        APPROVE,
        RETURN,
        REVOKE
    }

    public record TypeRequest(
            @NotBlank @Size(max = 120) String title,
            @Size(max = 2000) String description,
            @NotBlank @Size(max = 4000) String criteriaText,
            @Min(1) @Max(3660) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer validityDays,
            @NotNull @JsonDeserialize(using = StrictBooleanDeserializer.class)
                    Boolean acceptingApplications,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record ClaimRequest(
            @NotNull @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long typeId,
            @NotNull @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long criterionId,
            @NotBlank String completedOn,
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

    public record Type(
            Long id,
            String title,
            String description,
            boolean acceptingApplications,
            int version,
            Long currentCriterionId,
            int currentRevisionNumber,
            String criteriaText,
            Integer validityDays,
            List<String> allowedActions) {}

    public record Criterion(
            Long id,
            Long typeId,
            int revisionNumber,
            String title,
            String description,
            String criteriaText,
            Integer validityDays,
            String createdByName,
            LocalDateTime createdAt) {}

    public record Claim(
            Long id,
            Long typeId,
            String typeTitle,
            Long criterionId,
            int criterionRevisionNumber,
            boolean criteriaChanged,
            Long clubProfileId,
            String memberName,
            boolean mine,
            boolean memberActive,
            String applicationKind,
            Long previousClaimId,
            LocalDate completedOn,
            String evidenceText,
            String evidenceUrl,
            String statusCode,
            String effectCode,
            int version,
            LocalDateTime submittedAt,
            LocalDateTime recognizedAt,
            LocalDate validFrom,
            LocalDate validUntil,
            Long latestSubmissionEventId,
            Long latestApprovalEventId,
            String latestReviewNote,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<String> allowedActions) {}

    public record Recognition(
            Long claimId,
            Long typeId,
            String typeTitle,
            String recognizedTitle,
            Long criterionId,
            int criterionRevisionNumber,
            Long clubProfileId,
            String memberName,
            boolean mine,
            String applicationKind,
            Long previousClaimId,
            LocalDateTime recognizedAt,
            LocalDate validFrom,
            LocalDate validUntil,
            String statusCode,
            String effectCode,
            boolean renewalEligible,
            Long ongoingClaimId,
            String ongoingStatusCode,
            List<String> allowedActions) {}

    public record Event(
            Long id,
            Long claimId,
            Long typeId,
            Long sourceEventId,
            String actionCode,
            String fromStatusCode,
            String toStatusCode,
            String note,
            String actorName,
            String actorMode,
            String memberName,
            Long criterionId,
            int criterionRevisionNumber,
            String title,
            String description,
            String criteriaText,
            Integer validityDays,
            Long previousClaimId,
            String applicationKind,
            LocalDate completedOn,
            String evidenceText,
            String evidenceUrl,
            LocalDateTime recognizedAt,
            LocalDate validFrom,
            LocalDate validUntil,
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
            long pendingCount,
            long overdueCount) {}

    public record RecognitionPage(
            List<Recognition> recognitions,
            boolean hasMore,
            boolean canViewAdmin,
            boolean canManage,
            LocalDate serverToday) {}

    public record TypePage(
            List<Type> types,
            boolean hasMore,
            boolean canViewAdmin,
            boolean canManage,
            LocalDate serverToday) {}

    public record TypeDetail(
            Type type,
            List<Criterion> revisions,
            boolean hasMoreRevisions,
            int revisionPage,
            Recognition currentRecognition,
            Claim ongoingClaim,
            boolean canApply,
            String applicationKind,
            Long previousClaimId,
            String blockingReason,
            boolean canViewAdmin,
            boolean canManage,
            LocalDate serverToday) {}

    public record Detail(
            Claim claim,
            Type type,
            Criterion criterion,
            Criterion currentCriterion,
            Recognition previousRecognition,
            Recognition currentRecognition,
            List<Event> events,
            boolean hasMoreEvents,
            int eventPage,
            boolean canViewAdmin,
            boolean canManage,
            LocalDateTime serverNow) {}
}
