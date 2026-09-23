package semo.back.service.feature.sponsorship.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class SponsorshipContracts {
    private SponsorshipContracts() {}

    public enum Scope {
        EQUIPMENT,
        APPAREL,
        FOOD_BEVERAGE,
        VENUE,
        TRAINING,
        MEDIA,
        TRANSPORT,
        OTHER
    }

    public enum Party {
        CLUB,
        PARTNER
    }

    public enum Action {
        ACTIVATE,
        CANCEL_AGREEMENT,
        TERMINATE_AGREEMENT,
        CLOSE_AGREEMENT,
        REMOVE_OBLIGATION,
        SUBMIT_PROOF,
        VERIFY_PROOF,
        RETURN_PROOF,
        MARK_UNFULFILLED,
        REOPEN_OBLIGATION,
        REASSIGN
    }

    public record AgreementRequest(
            @NotBlank @Size(max = 100) String partnerName,
            @NotBlank @Size(max = 120) String title,
            @NotBlank @Size(max = 2000) String publicSummary,
            @NotBlank @Size(max = 2000) String terms,
            @NotBlank String startsOn,
            @NotBlank String endsOn,
            @NotBlank String scopeCode,
            @NotNull @JsonDeserialize(using = StrictBooleanDeserializer.class) Boolean exclusive,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long previousAgreementId,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record ObligationRequest(
            @NotBlank String partyCode,
            @NotBlank @Size(max = 120) String title,
            @NotBlank @Size(max = 2000) String description,
            @NotBlank String dueOn,
            @NotNull @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long assigneeProfileId,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record EventRequest(
            @NotBlank String operationKey,
            @NotBlank String actionCode,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long obligationId,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long assigneeProfileId,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long sourceEventId,
            @Size(max = 2000) String evidenceText,
            @Size(max = 2000) String evidenceUrl,
            @Size(max = 1000) String note) {}

    public record Agreement(
            Long id,
            String partnerName,
            String title,
            String publicSummary,
            String terms,
            LocalDate startsOn,
            LocalDate endsOn,
            String scopeCode,
            boolean exclusive,
            String statusCode,
            int version,
            Long previousAgreementId,
            LocalDate terminatedOn,
            long totalObligations,
            long verifiedCount,
            long unfulfilledCount,
            long invalidObligationCount,
            boolean mine,
            List<String> allowedActions) {}

    public record Proof(
            Long eventId,
            String evidenceText,
            String evidenceUrl,
            String submittedByName,
            LocalDateTime submittedAt) {}

    public record Obligation(
            Long id,
            String partyCode,
            String title,
            String description,
            LocalDate dueOn,
            String statusCode,
            Long assigneeProfileId,
            String assigneeName,
            boolean mine,
            boolean assigneeActive,
            boolean withinPeriod,
            Proof latestSubmission,
            Long latestResolutionEventId,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<String> allowedActions) {}

    public record Event(
            Long id,
            Long agreementId,
            Long obligationId,
            Long sourceEventId,
            String actionCode,
            String fromStatusCode,
            String toStatusCode,
            String note,
            String evidenceText,
            String evidenceUrl,
            String actorName,
            String actorMode,
            String assigneeName,
            int version,
            LocalDateTime createdAt) {}

    public record Home(
            Long clubId,
            String clubName,
            boolean canViewAdmin,
            boolean canManage,
            LocalDate serverToday,
            List<Agreement> agreements,
            boolean hasMore,
            long pendingCount,
            long overdueCount,
            long reviewCount,
            long closingCount) {}

    public record Detail(
            Agreement agreement,
            List<Obligation> obligations,
            List<Event> events,
            boolean hasMoreObligations,
            boolean hasMoreEvents,
            int obligationPage,
            int eventPage,
            boolean canViewAdmin,
            boolean canManage,
            LocalDate serverToday) {}

    public record Assignee(Long clubProfileId, String displayName) {}

    public record AssigneePage(List<Assignee> members, boolean hasMore, int page) {}
}
