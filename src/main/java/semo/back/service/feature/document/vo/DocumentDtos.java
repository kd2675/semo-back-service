package semo.back.service.feature.document.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class DocumentDtos {
    private DocumentDtos() {}

    public record DraftRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 20000) String content,
            @Size(max = 1000) String referenceUrl,
            @PositiveOrZero Long revision) {}

    public record ActionRequest(@NotNull @PositiveOrZero Long revision) {}

    public record Summary(
            Long documentId,
            String title,
            String statusCode,
            int publishedVersion,
            boolean draftPending,
            LocalDateTime updatedAt) {}

    public record Page(
            List<Summary> items,
            int page,
            boolean hasNext,
            boolean canManage,
            boolean canOperate) {}

    public record Detail(
            Long documentId,
            String title,
            String content,
            String referenceUrl,
            String statusCode,
            int publishedVersion,
            boolean draftPending,
            Long revision,
            boolean canManage,
            boolean canOperate) {}

    public record Version(
            Long documentId,
            int versionNumber,
            String title,
            String content,
            String referenceUrl,
            Long publishedByClubProfileId,
            LocalDateTime publishedAt) {}

    public record VersionSummary(int versionNumber, String title, LocalDateTime publishedAt) {}

    public record Versions(List<VersionSummary> items, int page, boolean hasNext) {}
}
