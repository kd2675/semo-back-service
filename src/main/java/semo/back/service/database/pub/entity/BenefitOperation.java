package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "benefit_operation",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_benefit_operation_key",
                        columnNames = {"club_id", "operation_key"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Immutable
public class BenefitOperation extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "benefit_operation_id")
    private Long benefitOperationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "operation_key", nullable = false, length = 36)
    private String operationKey;

    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "benefit_event_id", nullable = false)
    private Long benefitEventId;
}
