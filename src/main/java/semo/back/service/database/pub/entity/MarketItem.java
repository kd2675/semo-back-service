package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "market_item",
        uniqueConstraints = @UniqueConstraint(columnNames = {"club_id", "request_key"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MarketItem extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "item_id")
    private Long itemId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "seller_profile_id", nullable = false)
    private Long sellerProfileId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "description", nullable = false, length = 3000)
    private String description;

    @Column(name = "category_code", nullable = false, length = 20)
    private String category;

    @Column(name = "trade_type", nullable = false, length = 10)
    private String tradeType;

    @Column(name = "price", nullable = false)
    private Long price;

    @Column(name = "condition_label", nullable = false, length = 200)
    private String conditionLabel;

    @Column(name = "area_label", nullable = false, length = 200)
    private String area;

    @Column(name = "status_code", nullable = false, length = 20)
    private String status;

    @Column(name = "hidden", nullable = false)
    private boolean hidden;

    @Column(name = "moderation_reason", nullable = false, length = 1000)
    private String moderationReason;

    @Column(name = "reserved_application_id", nullable = true)
    private Long reservedApplicationId;

    @Column(name = "content_version", nullable = false)
    private Long contentVersion;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
