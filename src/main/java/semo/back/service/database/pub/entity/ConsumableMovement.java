package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@org.hibernate.annotations.Immutable
@Table(
        name = "consumable_movement",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_consumable_movement_operation",
                    columnNames = {"club_id", "operation_key"}),
            @UniqueConstraint(
                    name = "uk_consumable_movement_request",
                    columnNames = "consumable_request_id")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ConsumableMovement extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "consumable_movement_id")
    private Long consumableMovementId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "consumable_item_id", nullable = false)
    private Long consumableItemId;

    @Column(name = "item_name", nullable = false, length = 120)
    private String itemName;

    @Column(name = "unit", nullable = false, length = 20)
    private String unit;

    @Column(name = "type_code", nullable = false, length = 20)
    private String typeCode;

    @Column(name = "operation_key", nullable = false, length = 36)
    private String operationKey;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "expected_quantity")
    private Integer expectedQuantity;

    @Column(name = "delta", nullable = false)
    private int delta;

    @Column(name = "balance_after", nullable = false)
    private int balanceAfter;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "consumable_request_id")
    private Long consumableRequestId;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;
}
