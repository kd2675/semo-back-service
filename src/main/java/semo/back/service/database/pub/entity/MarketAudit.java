package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "market_audit")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MarketAudit extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id")
    private Long auditId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "application_id", nullable = true)
    private Long applicationId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "action_code", nullable = false, length = 32)
    private String action;

    @Column(name = "detail", nullable = false, length = 1500)
    private String detail;

    @Column(name = "content_version", nullable = false)
    private Long contentVersion;
}
