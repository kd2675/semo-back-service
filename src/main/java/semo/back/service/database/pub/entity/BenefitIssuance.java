package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "benefit_issuance")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class BenefitIssuance extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "benefit_issuance_id")
    private Long benefitIssuanceId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "membership_benefit_id", nullable = false)
    private Long membershipBenefitId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

    @Column(name = "member_name", nullable = false, length = 100)
    private String memberName;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    public void changeStatus(String status) {
        statusCode = status;
    }
}
