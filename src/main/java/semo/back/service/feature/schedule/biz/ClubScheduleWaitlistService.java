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

    /**
     * 모임에 속한 일정 행을 잠그고 참석 변경의 직렬화 기준으로 반환한다.
     *
     * 처리 규칙: 정원 검사와 대기 승급을 실행하는 호출 경로에서 같은 일정 행 잠금을 공유한다.
     *
     * 주의: 반환 뒤의 변경 작업이 끝날 때까지 호출 트랜잭션을 유지해야 한다.
     */
    public ClubScheduleEvent lock(Long clubId, Long eventId) {
        return events.findForUpdate(eventId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "ScheduleEvent", "eventId", eventId));
    }

    /**
     * 참석 응답을 정원과 기존 대기 순서에 맞게 저장한다.
     *
     * 처리 규칙: 기존 대기자를 먼저 정리·승급한 뒤 신규 참석의 정원 초과를 WAITLISTED로 바꾸고, 저장 후 빈자리를 다시 배정한다.
     *
     * 주의: 호출자가 일정 행 잠금을 보유해야 하며 같은 대기 신청 재전송으로 순번을 새로 부여하지 않는다.
     */
    public String respond(ClubScheduleEvent event, Long profileId, String requested) {
        if (!ScheduleWaitlistState.open(event)) {
            throw new SemoException.ValidationException("참석 응답이 마감된 일정입니다.");
        }

        // 신규 신청보다 기존 대기자에게 먼저 빈자리를 배정해야 선착순이 유지된다.
        reconcileLocked(event);

        var rows = rows(event);
        var current =
                rows.stream()
                        .filter(p -> p.getClubProfileId().equals(profileId))
                        .findFirst()
                        .orElse(null);

        if (current != null
                && current.getAttendanceStatus() != null
                && !"GOING".equals(requested)) {
            throw new SemoException.ValidationException("출석 확인된 일정은 운영자에게 변경을 요청해주세요.");
        }

        if (current != null
                && (requested.equals(current.getParticipationStatus())
                        || "GOING".equals(requested)
                                && "WAITLISTED".equals(current.getParticipationStatus()))) {
            return current.getParticipationStatus();
        }

        String result = requested;

        if ("GOING".equals(requested)
                && event.getAttendeeLimit() != null
                && going(rows) >= event.getAttendeeLimit()) {
            result = "WAITLISTED";
        }

        if (current == null) {
            current =
                    participants.save(
                            ClubEventParticipant.builder()
                                    .eventId(event.getEventId())
                                    .clubProfileId(profileId)
                                    .participationStatus(result)
                                    .build());
        }

        Long order =
                "WAITLISTED".equals(result)
                        ? rows.stream()
                                        .map(ClubEventParticipant::getWaitlistOrder)
                                        .filter(java.util.Objects::nonNull)
                                        .max(Long::compareTo)
                                        .orElse(0L)
                                + 1
                        : null;

        current.respond(result, order, LocalDateTime.now(ZoneId.of("Asia/Seoul")));
        participants.flush();
        reconcileLocked(event);

        return result;
    }

    /**
     * 정원 변경이 이미 확정된 참석자를 밀어내지 않는지 검증한다.
     *
     * 처리 규칙: 제한 없음은 허용하고 유한 정원은 1명 이상이어야 하며, 변경한 정원이 현재 확정 참석 수보다 작으면 거절한다.
     */
    public void validateCapacityChange(ClubScheduleEvent event, Integer limit) {
        if (limit != null && limit < 1) {
            throw new SemoException.ValidationException("정원은 1명 이상이거나 제한 없음이어야 합니다.");
        }
        if (limit != null
                && !java.util.Objects.equals(limit, event.getAttendeeLimit())
                && limit < going(rows(event))) {
            throw new SemoException.ValidationException("확정된 참석 인원보다 정원을 줄일 수 없습니다.");
        }
    }

    /**
     * 현장 출석 처리가 참석 정원과 대기 순서를 우회하지 않는지 확인한다.
     *
     * 처리 규칙: 이미 확정된 참석자는 허용하되 신규 출석 대상은 대기자가 있거나 정원이 찼으면 거절한다.
     */
    public void requireAvailableForAttendance(
            ClubScheduleEvent event, ClubEventParticipant current) {
        if (current != null && "GOING".equals(current.getParticipationStatus())) {
            return;
        }

        var rows = rows(event);

        if (rows.stream().anyMatch(p -> "WAITLISTED".equals(p.getParticipationStatus()))
                || event.getAttendeeLimit() != null && going(rows) >= event.getAttendeeLimit()) {
            throw new SemoException.ValidationException(
                    "정원이 찼거나 대기자가 있습니다. 확정된 참석자만 출석 처리할 수 있습니다.");
        }
    }

    public void reconcile(Long clubId, Long eventId) {
        var event = lock(clubId, eventId);

        if (features.isFeatureEnabled(clubId, "SCHEDULE_MANAGE")) {
            reconcileLocked(event);
        }
    }

    /**
     * 탈퇴·마감·빈자리 변화에 맞춰 일정 대기열을 정리한다.
     *
     * 처리 규칙: 응답 가능한 일정에서는 순번대로 빈자리를 배정하고, 마감된 일정에서는 대기를 취소하며 상태 변경과 알림을 함께 저장한다.
     *
     * 주의: 호출자가 일정 행 잠금을 보유해야 하며 확인된 과거 출석을 탈퇴만으로 취소하지 않는다.
     */
    public void reconcileLocked(ClubScheduleEvent event) {
        var rows = rows(event);
        var active =
                rows.isEmpty()
                        ? java.util.Set.<Long>of()
                        : profiles
                                .findMemberDisplays(
                                        event.getClubId(),
                                        rows.stream()
                                                .map(ClubEventParticipant::getClubProfileId)
                                                .toList())
                                .stream()
                                .filter(p -> p.active())
                                .map(p -> p.clubProfileId())
                                .collect(Collectors.toSet());

        for (var row : rows) {
            if (!active.contains(row.getClubProfileId())
                    && ("GOING".equals(row.getParticipationStatus())
                                    && ScheduleWaitlistState.open(event)
                                    && row.getAttendanceStatus() == null
                            || "WAITLISTED".equals(row.getParticipationStatus()))) {
                row.respond("CANCELED", null, null);
            }
        }

        var waiting =
                rows.stream()
                        .filter(p -> "WAITLISTED".equals(p.getParticipationStatus()))
                        .sorted(ScheduleWaitlistState.ORDER)
                        .toList();

        // 마감 뒤 생긴 빈자리는 새 참석으로 채우지 않고 남은 대기만 종료한다.
        if (!ScheduleWaitlistState.open(event)) {
            for (var row : waiting) {
                row.respond("CANCELED", null, null);

                notify(event, row, false);
            }

            return;
        }

        long available =
                event.getAttendeeLimit() == null
                        ? waiting.size()
                        : Math.max(0, event.getAttendeeLimit() - going(rows));

        for (var row : waiting.stream().limit(available).toList()) {
            row.respond("GOING", null, null);

            notify(event, row, true);
        }
    }

    private void notify(ClubScheduleEvent event, ClubEventParticipant row, boolean promoted) {
        notifications.notifyClubProfile(
                row.getClubProfileId(),
                new NotificationCommand(
                        event.getClubId(),
                        promoted ? "SCHEDULE_WAITLIST_PROMOTED" : "SCHEDULE_WAITLIST_CLOSED",
                        promoted ? "대기 중인 일정의 참석이 확정됐습니다" : "일정 대기가 종료됐습니다",
                        "'"
                                + event.getTitle()
                                + "' "
                                + (promoted
                                        ? "일정에 자리가 생겨 선착순으로 참석이 확정됐습니다."
                                        : "일정의 참석 응답이 마감되어 대기가 종료됐습니다."),
                        "SCHEDULE_EVENT",
                        event.getEventId(),
                        "/clubs/" + event.getClubId() + "/schedule/" + event.getEventId(),
                        "schedule-waitlist:"
                                + event.getEventId()
                                + ":"
                                + row.getClubEventParticipantId()
                                + ":"
                                + row.getWaitlistOrder()
                                + ":"
                                + promoted));
    }

    /**
     * 일정 삭제로 대기가 종료됨을 대기자에게 알린다.
     *
     * 처리 규칙: 현재 WAITLISTED 대상에 삭제 전용 중복 방지 키를 사용한 알림을 생성한다.
     *
     * 주의: 이 메소드는 삭제 안내를 담당하며 일정 삭제 자체는 호출자가 수행한다.
     */
    public void closeForDeletion(ClubScheduleEvent event) {
        for (var row : rows(event)) {
            if ("WAITLISTED".equals(row.getParticipationStatus())) {
                notifications.notifyClubProfile(
                        row.getClubProfileId(),
                        new NotificationCommand(
                                event.getClubId(),
                                "SCHEDULE_WAITLIST_CLOSED",
                                "대기 중인 일정이 삭제됐습니다",
                                "'" + event.getTitle() + "' 일정이 삭제되어 대기가 종료됐습니다.",
                                "SCHEDULE_EVENT",
                                event.getEventId(),
                                "/clubs/" + event.getClubId() + "/schedule",
                                "schedule-waitlist-deleted:"
                                        + event.getEventId()
                                        + ":"
                                        + row.getClubEventParticipantId()
                                        + ":"
                                        + row.getWaitlistOrder()));
            }
        }
    }

    private List<ClubEventParticipant> rows(ClubScheduleEvent event) {
        return participants.findByEventIdIn(List.of(event.getEventId()));
    }

    private long going(List<ClubEventParticipant> rows) {
        return rows.stream().filter(p -> "GOING".equals(p.getParticipationStatus())).count();
    }
}
