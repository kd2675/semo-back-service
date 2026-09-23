package semo.back.service.database.pub.entity;

import java.time.LocalDate;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "sponsorship_obligation")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class SponsorshipObligation extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "sponsorship_obligation_id")
    private Long sponsorshipObligationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "sponsorship_agreement_id", nullable = false)
    private Long sponsorshipAgreementId;

    @Column(name = "party_code", nullable = false, length = 20)
    private String partyCode;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "due_on", nullable = false)
    private LocalDate dueOn;

    @Column(name = "assignee_profile_id", nullable = false)
    private Long assigneeProfileId;

    @Column(name = "assignee_name", nullable = false, length = 100)
    private String assigneeName;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    public void update(
            String partyCode,
            String title,
            String description,
            LocalDate dueOn,
            Long assigneeProfileId,
            String assigneeName) {
        this.partyCode = partyCode;
        this.title = title;
        this.description = description;
        this.dueOn = dueOn;
        this.assigneeProfileId = assigneeProfileId;
        this.assigneeName = assigneeName;
    }

    public void changeStatus(String status) {
        statusCode = status;
    }

    public void reassign(Long profileId, String name) {
        assigneeProfileId = profileId;
        assigneeName = name;
        statusCode = "OPEN";
    }
}
