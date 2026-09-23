package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "locker_resource",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_locker_resource_label",
                        columnNames = {"club_id", "resource_label"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class LockerResource extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "locker_resource_id")
    private Long lockerResourceId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "resource_label", nullable = false, length = 80)
    private String resourceLabel;

    @Column(name = "location", nullable = false, length = 200)
    private String location;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "pickup_instructions", nullable = false, length = 2000)
    private String pickupInstructions;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "row_version", nullable = false)
    private int version;

    public void update(
            String label,
            String location,
            String description,
            String instructions,
            boolean active) {
        this.resourceLabel = label;
        this.location = location;
        this.description = description;
        this.pickupInstructions = instructions;
        this.active = active;
    }

    public void incrementVersion() {
        version++;
    }
}
