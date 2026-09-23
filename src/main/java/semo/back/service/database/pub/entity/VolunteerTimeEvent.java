package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "volunteer_time_event")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Immutable
public class VolunteerTimeEvent extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "volunteer_time_event_id")
    private Long volunteerTimeEventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "volunteer_time_claim_id", nullable = false)
    private Long volunteerTimeClaimId;

    @Column(name = "source_event_id", nullable = true)
    private Long sourceEventId;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "member_name", nullable = false, length = 100)
    private String memberName;

    @Column(name = "activity_title", nullable = false, length = 120)
    private String activityTitle;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalDateTime endsAt;

    @Column(name = "break_minutes", nullable = false)
    private int breakMinutes;

    @Column(name = "recorded_minutes", nullable = false)
    private int recordedMinutes;

    @Column(name = "evidence_text", nullable = false, length = 2000)
    private String evidenceText;

    @Column(name = "evidence_url", nullable = true, length = 2000)
    private String evidenceUrl;

    @Column(name = "action_code", nullable = false, length = 30)
    private String actionCode;

    @Column(name = "from_status_code", nullable = false, length = 20)
    private String fromStatusCode;

    @Column(name = "to_status_code", nullable = false, length = 20)
    private String toStatusCode;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "credit_delta_minutes", nullable = false)
    private int creditDeltaMinutes;

    @Column(name = "credited_minutes_after", nullable = false)
    private int creditedMinutesAfter;

    @Column(name = "row_version", nullable = false)
    private int version;
}
