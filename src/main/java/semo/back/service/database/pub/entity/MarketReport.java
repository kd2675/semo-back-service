package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "market_report",
        uniqueConstraints =
                @UniqueConstraint(columnNames = {"club_id", "reporter_profile_id", "request_key"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MarketReport extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "report_id")
    private Long reportId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "reporter_profile_id", nullable = false)
    private Long reporterProfileId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "category_code", nullable = false, length = 20)
    private String category;

    @Column(name = "reason", nullable = false, length = 1500)
    private String reason;

    @Column(name = "status_code", nullable = false, length = 20)
    private String status;

    @Column(name = "resolution", nullable = false, length = 1500)
    private String resolution;

    @Column(name = "reviewer_name", nullable = false, length = 100)
    private String reviewerName;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
