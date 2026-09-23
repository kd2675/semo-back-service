package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "maintenance_operation",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_maintenance_operation_key",
                        columnNames = {"club_id", "operation_key"}))
@org.hibernate.annotations.Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class MaintenanceOperation extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "maintenance_operation_id")
    private Long maintenanceOperationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "operation_key", nullable = false, length = 36)
    private String operationKey;

    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;

    @Column(name = "command_code", nullable = false, length = 30)
    private String commandCode;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "maintenance_ticket_id", nullable = true)
    private Long maintenanceTicketId;

    @Column(name = "maintenance_event_id", nullable = true)
    private Long maintenanceEventId;

    @Column(name = "maintenance_inspection_id", nullable = true)
    private Long maintenanceInspectionId;
}
