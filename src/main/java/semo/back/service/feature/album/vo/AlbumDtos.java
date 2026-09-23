package semo.back.service.feature.album.vo;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.constraints.*;

public final class AlbumDtos {
    private AlbumDtos() {}

    public record Page<T>(List<T> items, int page, boolean hasNext) {}

    public record Input(
            @NotBlank @Size(max = 36) String requestKey,
            Long revision,
            @NotBlank @Size(max = 160) String title,
            @Size(max = 5000) String description,
            LocalDate activityDate,
            Long sourceNoticeId) {}

    public record PhotoInput(
            @NotBlank @Size(max = 36) String requestKey,
            @Size(max = 1000) String caption,
            Long sourceNoticeId) {}

    public record Command(@NotNull Long revision, @Size(max = 1000) String reason) {}

    public record Saved(Long albumId, Long photoId) {}

    public record Summary(
            Long albumId,
            String title,
            String description,
            LocalDate activityDate,
            String status,
            Photo cover) {}

    public record Home(Page<Summary> albums, boolean canManage) {}

    public record Detail(
            Long albumId,
            String title,
            String description,
            LocalDate activityDate,
            String status,
            Long revision,
            Long sourceNoticeId,
            String sourceHref,
            Photo cover,
            Page<Photo> photos,
            boolean canManage) {}

    public record Photo(
            Long photoId,
            Long revision,
            String caption,
            String ownerName,
            String status,
            boolean mine,
            boolean deletionRequested,
            String reviewReason,
            Long attachmentId,
            String imageUrl,
            Long sourceNoticeId) {}

    public record Source(
            Long noticeId,
            String title,
            LocalDate activityDate,
            String imageUrl,
            String href,
            boolean canLink) {}

    public record Audit(
            Long auditId, String actorName, String action, String detail, String createdAt) {}
}
