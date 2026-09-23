package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "equipment_item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class EquipmentItem extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "equipment_item_id")
    private Long equipmentItemId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", length = 1000)
    private String description;

    @Column(name = "location", length = 200)
    private String location;

    @Column(name = "active", nullable = false)
    private boolean active;

    public void update(String name, String description, String location, boolean active) {
        this.name = name;
        this.description = description;
        this.location = location;
        this.active = active;
    }
}
