package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "carpool_event")
@org.hibernate.annotations.Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CarpoolEvent extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "carpool_event_id")
    private Long carpoolEventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "carpool_ride_id", nullable = false)
    private Long carpoolRideId;

    @Column(name = "carpool_request_id", nullable = true)
    private Long carpoolRequestId;

    @Column(name = "action_code", nullable = false, length = 30)
    private String actionCode;

    @Column(name = "from_status_code", nullable = false, length = 20)
    private String fromStatusCode;

    @Column(name = "to_status_code", nullable = false, length = 20)
    private String toStatusCode;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "subject_club_profile_id", nullable = true)
    private Long subjectClubProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "subject_name", nullable = false, length = 100)
    private String subjectName;

    @Column(name = "row_version", nullable = false)
    private int version;

}
