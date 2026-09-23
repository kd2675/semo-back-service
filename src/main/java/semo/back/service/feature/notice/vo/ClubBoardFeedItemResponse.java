package semo.back.service.feature.notice.vo;

import semo.back.service.feature.schedule.vo.ScheduleEventSummaryResponse;
import semo.back.service.feature.schedule.vo.ScheduleVoteSummaryResponse;
import semo.back.service.feature.tournament.vo.TournamentSummaryResponse;

public record ClubBoardFeedItemResponse(
        Long boardItemId,
        Integer readCount,
        String contentType,
        ClubNoticeSummaryResponse notice,
        ScheduleEventSummaryResponse event,
        ScheduleVoteSummaryResponse vote,
        TournamentSummaryResponse tournament,
        semo.back.service.feature.publiccontent.vo.PublicContentItem featureItem) {

    public ClubBoardFeedItemResponse(
            Long boardItemId,
            Integer readCount,
            String contentType,
            ClubNoticeSummaryResponse notice,
            ScheduleEventSummaryResponse event,
            ScheduleVoteSummaryResponse vote,
            TournamentSummaryResponse tournament) {
        this(boardItemId, readCount, contentType, notice, event, vote, tournament, null);
    }
}
