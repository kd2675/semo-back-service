package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "consumable_item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ConsumableItem extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "consumable_item_id")
    private Long consumableItemId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", nullable = false, length = 1000)
    private String description;

    @Column(name = "location", length = 200)
    private String location;

    @Column(name = "unit", nullable = false, length = 20)
    private String unit;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "low_stock_threshold", nullable = false)
    private int lowStockThreshold;

    @Column(name = "active", nullable = false)
    private boolean active;

    public void update(
            String name,
            String description,
            String location,
            String unit,
            int lowStockThreshold,
            boolean active) {
        this.name = name;
        this.description = description;
        this.location = location;
        this.unit = unit;
        this.lowStockThreshold = lowStockThreshold;
        this.active = active;
    }

    public void changeQuantity(int quantity) {
        if (quantity < 0 || quantity > 1_000_000) {
            throw new IllegalArgumentException("Quantity out of range");
        }

        this.quantity = quantity;
    }
}
