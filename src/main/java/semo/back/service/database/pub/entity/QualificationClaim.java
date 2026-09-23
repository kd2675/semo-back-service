package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "qualification_claim")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class QualificationClaim extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "qualification_claim_id")
    private Long qualificationClaimId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "qualification_type_id", nullable = false)
    private Long qualificationTypeId;

    @Column(name = "qualification_criterion_id", nullable = false)
    private Long qualificationCriterionId;

    @Column(name = "claimant_club_profile_id", nullable = false)
    private Long claimantClubProfileId;

    @Column(name = "member_name", nullable = false, length = 100)
    private String memberName;

    @Column(name = "previous_claim_id", nullable = true)
    private Long previousClaimId;

    @Column(name = "application_kind", nullable = false, length = 30)
    private String applicationKind;

    @Column(name = "completed_on", nullable = false)
    private LocalDate completedOn;

    @Column(name = "evidence_text", nullable = false, length = 2000)
    private String evidenceText;

    @Column(name = "evidence_url", nullable = true, length = 2000)
    private String evidenceUrl;

    @Column(name = "status_code", nullable = false, length = 30)
    private String statusCode;

    @Column(name = "row_version", nullable = false)
    private int version;

    @Column(name = "submitted_at", nullable = true)
    private LocalDateTime submittedAt;

    @Column(name = "recognized_at", nullable = true)
    private LocalDateTime recognizedAt;

    @Column(name = "valid_from", nullable = true)
    private LocalDate validFrom;

    @Column(name = "valid_until", nullable = true)
    private LocalDate validUntil;

    public void updateProof(
            Long criterionId, LocalDate completedOn, String evidenceText, String evidenceUrl) {
        qualificationCriterionId = criterionId;
        this.completedOn = completedOn;
        this.evidenceText = evidenceText;
        this.evidenceUrl = evidenceUrl;
    }

    public void incrementVersion() {
        version++;
    }

    public void transition(String status) {
        statusCode = status;
    }

    public void submit(LocalDateTime now) {
        statusCode = "SUBMITTED";
        submittedAt = now;
    }

    public void approve(LocalDateTime now, LocalDate end) {
        statusCode = "APPROVED";
        recognizedAt = now;
        validFrom = now.toLocalDate();
        validUntil = end;
    }
}
