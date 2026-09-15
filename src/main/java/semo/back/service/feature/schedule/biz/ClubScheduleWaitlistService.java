package semo.back.service.feature.schedule.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubEventParticipant;
import semo.back.service.database.pub.entity.ClubScheduleEvent;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.schedule.biz.support.ScheduleWaitlistState;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager")
public class ClubScheduleWaitlistService {
    private final ClubScheduleEventRepository events;
    private final ClubEventParticipantRepository participants;
    private final ClubProfileRepository profiles;
    private final ClubFeatureService features;
    private final ClubNotificationPublisher notifications;

    public ClubScheduleEvent lock(Long clubId, Long eventId) {
        return events.findForUpdate(eventId, clubId).orElseThrow(() -> new SemoException.ResourceNotFoundException("ScheduleEvent", "eventId", eventId));
    }

    public String respond(ClubScheduleEvent event, Long profileId, String requested) {
        if (!ScheduleWaitlistState.open(event)) throw new SemoException.ValidationException("참석 응답이 마감된 일정입니다.");
        reconcileLocked(event);
        var rows = rows(event);
        var current = rows.stream().filter(p -> p.getClubProfileId().equals(profileId)).findFirst().orElse(null);
        if (current != null && current.getAttendanceStatus() != null && !"GOING".equals(requested)) throw new SemoException.ValidationException("출석 확인된 일정은 운영자에게 변경을 요청해주세요.");
        if (current != null && (requested.equals(current.getParticipationStatus()) || "GOING".equals(requested) && "WAITLISTED".equals(current.getParticipationStatus()))) return current.getParticipationStatus();
        String result = requested;
        if ("GOING".equals(requested) && event.getAttendeeLimit() != null && going(rows) >= event.getAttendeeLimit()) result = "WAITLISTED";
        if (current == null) current = participants.save(ClubEventParticipant.builder().eventId(event.getEventId()).clubProfileId(profileId).participationStatus(result).build());
        Long order = "WAITLISTED".equals(result) ? rows.stream().map(ClubEventParticipant::getWaitlistOrder).filter(java.util.Objects::nonNull).max(Long::compareTo).orElse(0L) + 1 : null;
        current.respond(result, order, LocalDateTime.now(ZoneId.of("Asia/Seoul")));
        participants.flush();
        reconcileLocked(event);
        return result;
    }

    public void validateCapacityChange(ClubScheduleEvent event, Integer limit) {
        if (limit != null && limit < 1) throw new SemoException.ValidationException("정원은 1명 이상이거나 제한 없음이어야 합니다.");
        if (limit != null && !java.util.Objects.equals(limit, event.getAttendeeLimit()) && limit < going(rows(event))) throw new SemoException.ValidationException("확정된 참석 인원보다 정원을 줄일 수 없습니다.");
    }

    public void requireAvailableForAttendance(ClubScheduleEvent event, ClubEventParticipant current) {
        if (current != null && "GOING".equals(current.getParticipationStatus())) return;
        var rows = rows(event);
        if (rows.stream().anyMatch(p -> "WAITLISTED".equals(p.getParticipationStatus())) || event.getAttendeeLimit() != null && going(rows) >= event.getAttendeeLimit())
            throw new SemoException.ValidationException("정원이 찼거나 대기자가 있습니다. 확정된 참석자만 출석 처리할 수 있습니다.");
    }

    public void reconcile(Long clubId, Long eventId) {
        var event = lock(clubId, eventId);
        if (features.isFeatureEnabled(clubId, "SCHEDULE_MANAGE")) reconcileLocked(event);
    }

    /** Caller holds the event row lock; source status and notifications commit together. */
    public void reconcileLocked(ClubScheduleEvent event) {
        var rows = rows(event);
        var active = rows.isEmpty() ? java.util.Set.<Long>of() : profiles.findMemberDisplays(event.getClubId(), rows.stream().map(ClubEventParticipant::getClubProfileId).toList()).stream()
                .filter(p -> p.active()).map(p -> p.clubProfileId()).collect(Collectors.toSet());
        for (var row : rows) if (!active.contains(row.getClubProfileId()) && ("GOING".equals(row.getParticipationStatus()) && ScheduleWaitlistState.open(event) && row.getAttendanceStatus() == null || "WAITLISTED".equals(row.getParticipationStatus()))) row.respond("CANCELED", null, null);
        var waiting = rows.stream().filter(p -> "WAITLISTED".equals(p.getParticipationStatus())).sorted(ScheduleWaitlistState.ORDER).toList();
        if (!ScheduleWaitlistState.open(event)) {
            for (var row : waiting) { row.respond("CANCELED", null, null); notify(event, row, false); }
            return;
        }
        long available = event.getAttendeeLimit() == null ? waiting.size() : Math.max(0, event.getAttendeeLimit() - going(rows));
        for (var row : waiting.stream().limit(available).toList()) { row.respond("GOING", null, null); notify(event, row, true); }
    }

    private void notify(ClubScheduleEvent event, ClubEventParticipant row, boolean promoted) {
        notifications.notifyClubProfile(row.getClubProfileId(), new NotificationCommand(event.getClubId(), promoted ? "SCHEDULE_WAITLIST_PROMOTED" : "SCHEDULE_WAITLIST_CLOSED",
                promoted ? "대기 중인 일정의 참석이 확정됐습니다" : "일정 대기가 종료됐습니다",
                "'" + event.getTitle() + "' " + (promoted ? "일정에 자리가 생겨 선착순으로 참석이 확정됐습니다." : "일정의 참석 응답이 마감되어 대기가 종료됐습니다."),
                "SCHEDULE_EVENT", event.getEventId(), "/clubs/" + event.getClubId() + "/schedule/" + event.getEventId(),
                "schedule-waitlist:" + event.getEventId() + ":" + row.getClubEventParticipantId() + ":" + row.getWaitlistOrder() + ":" + promoted));
    }
    public void closeForDeletion(ClubScheduleEvent event) {
        for (var row : rows(event)) if ("WAITLISTED".equals(row.getParticipationStatus())) {
            notifications.notifyClubProfile(row.getClubProfileId(), new NotificationCommand(event.getClubId(), "SCHEDULE_WAITLIST_CLOSED", "대기 중인 일정이 삭제됐습니다",
                    "'" + event.getTitle() + "' 일정이 삭제되어 대기가 종료됐습니다.", "SCHEDULE_EVENT", event.getEventId(), "/clubs/" + event.getClubId() + "/schedule",
                    "schedule-waitlist-deleted:" + event.getEventId() + ":" + row.getClubEventParticipantId() + ":" + row.getWaitlistOrder()));
        }
    }
    private List<ClubEventParticipant> rows(ClubScheduleEvent event) { return participants.findByEventIdIn(List.of(event.getEventId())); }
    private long going(List<ClubEventParticipant> rows) { return rows.stream().filter(p -> "GOING".equals(p.getParticipationStatus())).count(); }
}
