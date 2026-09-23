package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "benefit_event")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Immutable
public class BenefitEvent extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "benefit_event_id")
    private Long benefitEventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "membership_benefit_id", nullable = false)
    private Long membershipBenefitId;

    @Column(name = "benefit_issuance_id", nullable = true)
    private Long benefitIssuanceId;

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

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "beneficiary_club_profile_id", nullable = true)
    private Long beneficiaryClubProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "member_name", nullable = false, length = 100)
    private String memberName;

    @Column(name = "row_version", nullable = false)
    private int version;
}
