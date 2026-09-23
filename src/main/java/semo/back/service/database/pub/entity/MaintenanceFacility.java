package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "maintenance_facility")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class MaintenanceFacility extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "maintenance_facility_id")
    private Long maintenanceFacilityId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "location", nullable = false, length = 200)
    private String location;

    @Column(name = "checklist", nullable = false, length = 1000)
    private String checklist;

    @Column(name = "inspection_interval_days", nullable = false)
    private int inspectionIntervalDays;

    @Column(name = "next_inspection_due_date", nullable = false)
    private LocalDate nextInspectionDueDate;

    @Column(name = "last_inspected_at", nullable = true)
    private LocalDateTime lastInspectedAt;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "row_version", nullable = false)
    private int version;

    public void update(
            String name,
            String location,
            String checklist,
            int intervalDays,
            LocalDate dueDate,
            boolean active) {
        this.name = name;
        this.location = location;
        this.checklist = checklist;
        this.inspectionIntervalDays = intervalDays;
        this.nextInspectionDueDate = dueDate;
        this.active = active;

        if (maintenanceFacilityId != null) {
            this.version++;
        }
    }

    public void inspect(LocalDateTime inspectedAt, LocalDate nextDueDate) {
        this.lastInspectedAt = inspectedAt;
        this.nextInspectionDueDate = nextDueDate;
        this.version++;
    }
}
