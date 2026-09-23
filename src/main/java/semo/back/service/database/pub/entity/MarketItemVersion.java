package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "market_item_version",
        uniqueConstraints = @UniqueConstraint(columnNames = {"item_id", "content_version"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MarketItemVersion extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "version_id")
    private Long versionId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "content_version", nullable = false)
    private Long contentVersion;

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

    @Column(name = "reason", nullable = false, length = 1000)
    private String reason;
}
