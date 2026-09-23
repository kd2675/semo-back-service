package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@org.hibernate.annotations.Immutable
@Entity
@Table(
        name = "club_rule_acknowledgement",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_club_rule_ack",
                        columnNames = {"rule_version_id", "club_profile_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ClubRuleAcknowledgement extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "acknowledgement_id")
    private Long acknowledgementId;

    @Column(name = "club_id", nullable = false, updatable = false)
    private Long clubId;

    @Column(name = "rule_version_id", nullable = false, updatable = false)
    private Long ruleVersionId;

    @Column(name = "club_profile_id", nullable = false, updatable = false)
    private Long clubProfileId;

    @Column(name = "member_name", nullable = false, length = 100, updatable = false)
    private String memberName;

    @Column(name = "acknowledged_at", nullable = false, updatable = false)
    private LocalDateTime acknowledgedAt;
}
