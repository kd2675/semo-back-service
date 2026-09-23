package semo.back.service.feature.contentops.vo;

import java.time.LocalDateTime;
import java.util.List;

public record ClubContentOperationsResponse(
        String clubName,
        List<String> kinds,
        List<String> createKinds,
        long attendancePendingCount,
        List<Item> items,
        int page,
        boolean hasNext) {

    public record Item(
            String kind,
            Long id,
            String title,
            String creatorMode,
            LocalDateTime startAt,
            String status,
            boolean pinned,
            boolean sharedBoard,
            boolean sharedCalendar,
            long pendingCount,
            boolean canEdit,
            boolean canDelete,
            boolean canManageAttendance) {}
}
