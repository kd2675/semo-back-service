package semo.back.service.feature.guest.vo;

import java.time.LocalDateTime;
import java.util.List;

public final class GuestDtos {
    private GuestDtos() {}

    public record Page<T>(List<T> items, int page, boolean hasNext) {}

    public record Policy(int maxVisits, boolean memberInvites, long revision) {}

    public record ClubInfo(
            Long clubId,
            String clubName,
            String description,
            String region,
            String meetingSchedule,
            String feeGuide,
            Policy policy,
            boolean canApply,
            boolean canSubmitForMember) {}

    public record Input(
            String requestKey,
            Long profileId,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            String message,
            Long eventId,
            String guestName,
            String guestContact) {

        public Input(
                String requestKey,
                Long profileId,
                LocalDateTime startsAt,
                LocalDateTime endsAt,
                String message,
                Long eventId) {
            this(requestKey, profileId, startsAt, endsAt, message, eventId, null, null);
        }
    }

    public record Command(Long revision, String reason, String meetingGuide) {}

    public record ScheduleOption(
            Long eventId, String title, LocalDateTime startsAt, LocalDateTime endsAt) {}

    public record Candidate(Long profileId, String name, String color) {}

    public record Application(
            Long applicationId,
            Long clubId,
            String clubName,
            String name,
            String message,
            String status,
            String reviewReason,
            boolean memberSubmitted,
            String submittedByName,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            LocalDateTime submittedAt,
            String meetingGuide,
            long revision,
            boolean canCancel,
            boolean canWithdraw,
            boolean canManage,
            boolean joined,
            boolean legacy,
            boolean started,
            Long eventId,
            String eventTitle,
            boolean scheduleChanged,
            boolean externalGuest,
            String guestContact) {}

    public record Home(ClubInfo club, Page<Application> applications, boolean canManage) {}

    public record Audit(
            Long auditId,
            String actorName,
            String action,
            String detail,
            LocalDateTime occurredAt) {}
}
