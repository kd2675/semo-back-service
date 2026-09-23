package semo.back.service.feature.guest.biz;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import semo.back.service.database.pub.entity.ClubScheduleEvent;
import semo.back.service.database.pub.repository.GuestApplicationRepository;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class GuestScheduleNotifier {
    private final GuestApplicationRepository applications;
    private final ClubNotificationPublisher notifications;

    /**
     * 연결 일정 변경을 게스트에게 알리고 신청 당시 시간은 보존한다.
     *
     * 처리 규칙: 본문·장소를 알림에 노출하지 않으며 게스트는 본인의 신청 상세에서 재확인한다.
     */
    public void changed(ClubScheduleEvent before, ClubScheduleEvent after) {
        if (after != null
                && Objects.equals(before.getStartAt(), after.getStartAt())
                && Objects.equals(before.getEndAt(), after.getEndAt())
                && before.isGuestApplicationsEnabled() == after.isGuestApplicationsEnabled()
                && Objects.equals(before.getEventStatus(), after.getEventStatus())) {
            return;
        }

        for (var a :
                applications.findByClubIdAndEventIdAndStatusCodeIn(
                        before.getClubId(),
                        before.getEventId(),
                        List.of("PENDING", "APPROVED", "WAITLISTED"))) {
            a.setRevision(a.getRevision() + 1);
            applications.save(a);
            notifications.notifyProfile(
                    a.getProfileId() == null ? a.getSubmittedByProfileId() : a.getProfileId(),
                    new NotificationCommand(
                            a.getClubId(),
                            "GUEST_VISIT_UPDATE",
                            "게스트 신청 일정 변경",
                            "연결한 일정이 변경되거나 신청이 중단되었습니다. 내 게스트 신청에서 확인해주세요.",
                            "GUEST_APPLICATION",
                            a.getApplicationId(),
                            "/guest/requests/" + a.getClubId() + "/" + a.getApplicationId(),
                            "guest-schedule:" + a.getApplicationId() + ":" + a.getRevision()));
        }
    }
}
