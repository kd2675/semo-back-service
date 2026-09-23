package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "volunteer_time_claim")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class VolunteerTimeClaim extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "volunteer_time_claim_id")
    private Long volunteerTimeClaimId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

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

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "row_version", nullable = false)
    private int version;

    @Column(name = "previous_claim_id", nullable = true)
    private Long previousClaimId;

    @Column(name = "submitted_at", nullable = true)
    private LocalDateTime submittedAt;

    public void update(
            String title,
            String description,
            LocalDateTime start,
            LocalDateTime end,
            int pause,
            int minutes,
            String evidence,
            String url) {
        this.activityTitle = title;
        this.description = description;
        this.startsAt = start;
        this.endsAt = end;
        this.breakMinutes = pause;
        this.recordedMinutes = minutes;
        this.evidenceText = evidence;
        this.evidenceUrl = url;
    }

    public void incrementVersion() {
        version++;
    }

    public void transition(String status, LocalDateTime submittedAt) {
        this.statusCode = status;

        if (submittedAt != null) {
            this.submittedAt = submittedAt;
        }
    }
}
