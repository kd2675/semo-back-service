package semo.back.service.feature.notice.vo;

import java.util.List;

public record ClubNoticeFeedResponse(
        Long clubId,
        String clubName,
        boolean admin,
        boolean canCreateNotice,
        boolean canCreateSchedule,
        boolean canCreatePoll,
        boolean canCreateTournament,
        List<ClubBoardFeedItemResponse> items,
        Long nextCursorBoardItemId,
        boolean hasNext,
        String nextCursor,
        List<semo.back.service.feature.publiccontent.vo.PublicContentFeed.Kind> kinds) {

    public ClubNoticeFeedResponse(
            Long clubId,
            String clubName,
            boolean admin,
            boolean canCreateNotice,
            boolean canCreateSchedule,
            boolean canCreatePoll,
            boolean canCreateTournament,
            List<ClubBoardFeedItemResponse> items,
            Long nextCursorBoardItemId,
            boolean hasNext) {
        this(
                clubId,
                clubName,
                admin,
                canCreateNotice,
                canCreateSchedule,
                canCreatePoll,
                canCreateTournament,
                items,
                nextCursorBoardItemId,
                hasNext,
                null,
                List.of());
    }
}
