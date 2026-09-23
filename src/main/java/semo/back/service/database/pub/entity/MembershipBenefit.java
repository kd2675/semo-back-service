package semo.back.service.database.pub.entity;

import java.time.LocalDate;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "membership_benefit")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MembershipBenefit extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "membership_benefit_id")
    private Long membershipBenefitId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "redemption_instructions", nullable = false, length = 2000)
    private String redemptionInstructions;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Column(name = "total_quantity", nullable = false)
    private int totalQuantity;

    @Column(name = "per_member_limit", nullable = false)
    private int perMemberLimit;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "row_version", nullable = false)
    private int version;

    public void update(
            String title,
            String description,
            String instructions,
            LocalDate startsOn,
            LocalDate endsOn,
            int totalQuantity,
            int perMemberLimit) {
        this.title = title;
        this.description = description;
        this.redemptionInstructions = instructions;
        this.startsOn = startsOn;
        this.endsOn = endsOn;
        this.totalQuantity = totalQuantity;
        this.perMemberLimit = perMemberLimit;

        if (membershipBenefitId != null) {
            advanceVersion();
        }
    }

    public void advanceVersion() {
        version++;
    }

    public void changeStatus(String status) {
        statusCode = status;
    }
}
