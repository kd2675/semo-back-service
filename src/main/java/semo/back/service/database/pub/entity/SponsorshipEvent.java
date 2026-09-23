package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "sponsorship_event")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Immutable
public class SponsorshipEvent extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "sponsorship_event_id")
    private Long sponsorshipEventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "sponsorship_agreement_id", nullable = false)
    private Long sponsorshipAgreementId;

    @Column(name = "sponsorship_obligation_id", nullable = true)
    private Long sponsorshipObligationId;

    @Column(name = "source_event_id", nullable = true)
    private Long sourceEventId;

    @Column(name = "action_code", nullable = false, length = 30)
    private String actionCode;

    @Column(name = "from_status_code", nullable = false, length = 20)
    private String fromStatusCode;

    @Column(name = "to_status_code", nullable = false, length = 20)
    private String toStatusCode;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "evidence_text", nullable = true, length = 2000)
    private String evidenceText;

    @Column(name = "evidence_url", nullable = true, length = 2000)
    private String evidenceUrl;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "assignee_profile_id", nullable = true)
    private Long assigneeProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "assignee_name", nullable = false, length = 100)
    private String assigneeName;

    @Column(name = "row_version", nullable = false)
    private int version;
}
