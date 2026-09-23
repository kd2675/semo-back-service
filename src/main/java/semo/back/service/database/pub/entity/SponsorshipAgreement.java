package semo.back.service.database.pub.entity;

import java.time.LocalDate;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "sponsorship_agreement")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class SponsorshipAgreement extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "sponsorship_agreement_id")
    private Long sponsorshipAgreementId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "partner_name", nullable = false, length = 100)
    private String partnerName;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "public_summary", nullable = false, length = 2000)
    private String publicSummary;

    @Column(name = "terms", nullable = false, length = 2000)
    private String terms;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Column(name = "scope_code", nullable = false, length = 30)
    private String scopeCode;

    @Column(name = "exclusive_flag", nullable = false)
    private boolean exclusive;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "previous_agreement_id", nullable = true)
    private Long previousAgreementId;

    @Column(name = "terminated_on", nullable = true)
    private LocalDate terminatedOn;

    @Column(name = "row_version", nullable = false)
    private int version;

    public void update(
            String partnerName,
            String title,
            String publicSummary,
            String terms,
            LocalDate startsOn,
            LocalDate endsOn,
            String scopeCode,
            boolean exclusive) {
        this.partnerName = partnerName;
        this.title = title;
        this.publicSummary = publicSummary;
        this.terms = terms;
        this.startsOn = startsOn;
        this.endsOn = endsOn;
        this.scopeCode = scopeCode;
        this.exclusive = exclusive;

        if (sponsorshipAgreementId != null) {
            advanceVersion();
        }
    }

    public void advanceVersion() {
        version++;
    }

    public void changeStatus(String status) {
        statusCode = status;
    }

    public void terminate(LocalDate date) {
        statusCode = "TERMINATED";
        terminatedOn = date;
    }
}
