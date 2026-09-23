package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "carpool_operation",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_carpool_operation_key",
                        columnNames = {"club_id", "operation_key"}))
@org.hibernate.annotations.Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CarpoolOperation extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "carpool_operation_id")
    private Long carpoolOperationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "operation_key", nullable = false, length = 36)
    private String operationKey;

    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "carpool_event_id", nullable = false)
    private Long carpoolEventId;
}
