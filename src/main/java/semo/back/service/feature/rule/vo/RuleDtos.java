package semo.back.service.feature.rule.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

import semo.back.service.common.json.*;

public final class RuleDtos {
    private RuleDtos() {}

    public record DraftRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 20000) String content,
            @NotBlank @Size(max = 1000) String changeReason,
            @NotNull LocalDate effectiveDate,
            @NotNull @JsonDeserialize(using = StrictBooleanDeserializer.class)
                    Boolean acknowledgementRequired,
            @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @Size(max = 36) String requestKey) {}

    public record ActionRequest(
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @Size(max = 1000) String reason) {}

    public record AcknowledgeRequest(
            @NotNull @Positive @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer versionNumber) {}

    public record Version(
            int versionNumber,
            String title,
            String content,
            String changeReason,
            LocalDate effectiveDate,
            boolean acknowledgementRequired,
            String status,
            String publisherName,
            LocalDateTime publishedAt,
            LocalDateTime cancelledAt,
            String cancelReason,
            LocalDateTime acknowledgedAt) {}

    public record VersionSummary(
            int versionNumber, String title, LocalDate effectiveDate, String status) {}

    public record Summary(
            Long ruleId,
            String title,
            boolean archived,
            boolean draftPending,
            Integer currentVersion,
            LocalDate effectiveDate,
            Integer scheduledVersion,
            LocalDate scheduledDate,
            boolean confirmationPending) {}

    public record Page(List<Summary> items, int page, boolean hasNext, boolean canManage) {}

    public record Detail(
            Long ruleId,
            Long revision,
            DraftRequest draft,
            boolean draftPending,
            LocalDateTime archivedAt,
            String archiveReason,
            Version current,
            Version scheduled,
            Version selected,
            List<VersionSummary> history,
            int historyPage,
            boolean hasMoreHistory,
            boolean canManage) {}

    public record Member(
            Long clubProfileId,
            String name,
            LocalDateTime acknowledgedAt,
            String acknowledgedName) {}

    public record Acknowledgements(
            List<Member> items,
            long activeMembers,
            long confirmedActiveMembers,
            int page,
            boolean hasNext,
            boolean historical) {}
}
