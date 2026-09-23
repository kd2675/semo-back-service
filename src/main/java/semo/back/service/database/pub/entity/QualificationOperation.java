package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "qualification_operation",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_qualification_operation_key",
                        columnNames = {"club_id", "operation_key"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Immutable
public class QualificationOperation extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "qualification_operation_id")
    private Long qualificationOperationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "operation_key", nullable = false, length = 36)
    private String operationKey;

    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "qualification_event_id", nullable = false)
    private Long qualificationEventId;
}
