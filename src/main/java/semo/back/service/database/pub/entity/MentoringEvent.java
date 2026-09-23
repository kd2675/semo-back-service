package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "mentoring_event")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Immutable
public class MentoringEvent extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "mentoring_event_id")
    private Long mentoringEventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "mentoring_program_id", nullable = false)
    private Long mentoringProgramId;

    @Column(name = "mentoring_enrollment_id", nullable = true)
    private Long mentoringEnrollmentId;

    @Column(name = "mentoring_match_id", nullable = true)
    private Long mentoringMatchId;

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

    @Column(name = "enrollment_club_profile_id", nullable = true)
    private Long enrollmentClubProfileId;

    @Column(name = "mentor_club_profile_id", nullable = true)
    private Long mentorClubProfileId;

    @Column(name = "mentee_club_profile_id", nullable = true)
    private Long menteeClubProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "mentor_name", nullable = false, length = 100)
    private String mentorName;

    @Column(name = "mentee_name", nullable = false, length = 100)
    private String menteeName;

    @Column(name = "row_version", nullable = false)
    private int version;
}
