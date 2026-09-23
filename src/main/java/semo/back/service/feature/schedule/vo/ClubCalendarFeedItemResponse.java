package semo.back.service.feature.schedule.vo;

import semo.back.service.feature.notice.vo.ClubNoticeSummaryResponse;
import semo.back.service.feature.tournament.vo.TournamentSummaryResponse;

public record ClubCalendarFeedItemResponse(
        Long calendarItemId,
        String contentType,
        ClubNoticeSummaryResponse notice,
        ScheduleEventSummaryResponse event,
        ScheduleVoteSummaryResponse vote,
        TournamentSummaryResponse tournament,
        semo.back.service.feature.publiccontent.vo.PublicContentItem moreContent) {

    public ClubCalendarFeedItemResponse(
            Long id,
            String type,
            ClubNoticeSummaryResponse notice,
            ScheduleEventSummaryResponse event,
            ScheduleVoteSummaryResponse vote,
            TournamentSummaryResponse tournament) {
        this(id, type, notice, event, vote, tournament, null);
    }
}
