package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "duty_event")
@org.hibernate.annotations.Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class DutyEvent extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "duty_event_id")
    private Long dutyEventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "duty_shift_id", nullable = false)
    private Long dutyShiftId;

    @Column(name = "duty_request_id", nullable = true)
    private Long dutyRequestId;

    @Column(name = "duty_assignment_id", nullable = true)
    private Long dutyAssignmentId;

    @Column(name = "action_code", nullable = false, length = 30)
    private String actionCode;

    @Column(name = "from_status_code", nullable = false, length = 30)
    private String fromStatusCode;

    @Column(name = "to_status_code", nullable = false, length = 30)
    private String toStatusCode;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "requester_club_profile_id", nullable = true)
    private Long requesterClubProfileId;

    @Column(name = "candidate_club_profile_id", nullable = true)
    private Long candidateClubProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "subject_name", nullable = false, length = 100)
    private String subjectName;

    @Column(name = "row_version", nullable = false)
    private int version;

}
