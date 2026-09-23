package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "qualification_event")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Immutable
public class QualificationEvent extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "qualification_event_id")
    private Long qualificationEventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "qualification_type_id", nullable = false)
    private Long qualificationTypeId;

    @Column(name = "qualification_claim_id", nullable = true)
    private Long qualificationClaimId;

    @Column(name = "qualification_criterion_id", nullable = false)
    private Long qualificationCriterionId;

    @Column(name = "criterion_revision_number", nullable = false)
    private int criterionRevisionNumber;

    @Column(name = "source_event_id", nullable = true)
    private Long sourceEventId;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "claimant_club_profile_id", nullable = true)
    private Long claimantClubProfileId;

    @Column(name = "action_code", nullable = false, length = 30)
    private String actionCode;

    @Column(name = "from_status_code", nullable = false, length = 30)
    private String fromStatusCode;

    @Column(name = "to_status_code", nullable = false, length = 30)
    private String toStatusCode;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "member_name", nullable = false, length = 100)
    private String memberName;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "criteria_text", nullable = false, length = 4000)
    private String criteriaText;

    @Column(name = "validity_days", nullable = true)
    private Integer validityDays;

    @Column(name = "previous_claim_id", nullable = true)
    private Long previousClaimId;

    @Column(name = "application_kind", nullable = true, length = 30)
    private String applicationKind;

    @Column(name = "completed_on", nullable = true)
    private LocalDate completedOn;

    @Column(name = "evidence_text", nullable = false, length = 2000)
    private String evidenceText;

    @Column(name = "evidence_url", nullable = true, length = 2000)
    private String evidenceUrl;

    @Column(name = "recognized_at", nullable = true)
    private LocalDateTime recognizedAt;

    @Column(name = "valid_from", nullable = true)
    private LocalDate validFrom;

    @Column(name = "valid_until", nullable = true)
    private LocalDate validUntil;

    @Column(name = "row_version", nullable = false)
    private int version;
}
