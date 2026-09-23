package semo.back.service.database.pub.entity;

import semo.back.service.common.jpa.CommonDateEntity;

import java.time.LocalDateTime;
import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "group_buy_order",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_group_buy_order_member",
                        columnNames = {"group_buy_campaign_id", "club_profile_id"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class GroupBuyOrder extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "group_buy_order_id", nullable = false)
    private Long orderId;

    @Column(name = "group_buy_campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

    @Column(name = "group_buy_option_id", nullable = false)
    private Long optionId;

    @Column(name = "option_name", nullable = false, length = 80)
    private String optionName;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "total_amount", nullable = false, precision = 16, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Builder.Default
    @Column(name = "closure_reason", nullable = false, length = 500)
    private String closureReason = "";

    @Column(name = "distributed_by_club_profile_id", nullable = true)
    private Long distributedByClubProfileId;

    @Column(name = "distributed_at", nullable = true)
    private LocalDateTime distributedAt;
}
