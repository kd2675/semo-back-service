package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "maintenance_inspection")
@org.hibernate.annotations.Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class MaintenanceInspection extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "maintenance_inspection_id")
    private Long maintenanceInspectionId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "maintenance_facility_id", nullable = false)
    private Long maintenanceFacilityId;

    @Column(name = "facility_name", nullable = false, length = 120)
    private String facilityName;

    @Column(name = "checklist", nullable = false, length = 1000)
    private String checklist;

    @Column(name = "result_code", nullable = false, length = 20)
    private String resultCode;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "inspected_at", nullable = false)
    private LocalDateTime inspectedAt;

    @Column(name = "previous_due_date", nullable = false)
    private LocalDate previousDueDate;

    @Column(name = "next_due_date", nullable = false)
    private LocalDate nextDueDate;

    @Column(name = "maintenance_ticket_id", nullable = true)
    private Long maintenanceTicketId;

}
