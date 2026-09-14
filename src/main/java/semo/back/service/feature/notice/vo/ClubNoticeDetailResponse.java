package semo.back.service.feature.notice.vo;

public record ClubNoticeDetailResponse(
        Long clubId,
        String clubName,
        boolean admin,
        Long noticeId,
        String title,
        String creatorMode,
        String content,
        String fileName,
        String imageUrl,
        String thumbnailUrl,
        Long authorClubProfileId,
        String authorDisplayName,
        String authorRoleCode,
        String publishedAtLabel,
        String updatedAtLabel,
        boolean pinned,
        String locationLabel,
        String scheduleAt,
        String scheduleAtLabel,
        String scheduleEndAt,
        String scheduleEndAtLabel,
        boolean scheduleTimeEnabled,
        boolean postedToBoard,
        boolean postedToCalendar,
        boolean canManage,
        boolean canEdit,
        boolean canDelete,
        String linkedTargetType,
        Long linkedTargetId
) {
}
