package semo.back.service.feature.schedule.biz.support;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

import semo.back.service.database.pub.entity.ClubEventParticipant;
import semo.back.service.database.pub.entity.ClubScheduleEvent;

public record ScheduleWaitlistState(int waitingCount, Integer myWaitlistPosition) {

    public static final Comparator<ClubEventParticipant> ORDER =
            Comparator.comparing(
                            ClubEventParticipant::getWaitlistOrder,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(ClubEventParticipant::getClubEventParticipantId);

    public static ScheduleWaitlistState of(
            List<ClubEventParticipant> participants, Long profileId) {
        var waiting =
                participants.stream()
                        .filter(p -> "WAITLISTED".equals(p.getParticipationStatus()))
                        .sorted(ORDER)
                        .toList();

        for (int i = 0; i < waiting.size(); i++) {
            if (profileId.equals(waiting.get(i).getClubProfileId())) {
                return new ScheduleWaitlistState(waiting.size(), i + 1);
            }
        }

        return new ScheduleWaitlistState(waiting.size(), null);
    }

    public static boolean open(ClubScheduleEvent event) {
        // Date-only events accept responses until the end of their first day.
        var cutoff =
                event.getStartAt().toLocalTime().equals(java.time.LocalTime.MIDNIGHT)
                        ? event.getStartAt().toLocalDate().plusDays(1).atStartOfDay()
                        : event.getStartAt();

        return event.isParticipationEnabled()
                && !"CANCELLED".equals(event.getEventStatus())
                && LocalDateTime.now(ZoneId.of("Asia/Seoul")).isBefore(cutoff);
    }
}
