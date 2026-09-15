package semo.back.service.feature.schedule.vo;

import java.util.List;

public record ClubScheduleResponse(
        Long clubId,
        String clubName,
        boolean admin,
        boolean canCreateNotice,
        boolean canCreateSchedule,
        boolean canCreatePoll,
        int calendarYear,
        int calendarMonth,
        ScheduleOverviewResponse overview,
        List<ClubCalendarFeedItemResponse> items
) {
}
