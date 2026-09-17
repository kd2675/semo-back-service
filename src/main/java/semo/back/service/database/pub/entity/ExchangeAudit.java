package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "exchange_audit")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ExchangeAudit extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id")
    private Long auditId;

    @Column(name = "exchange_id", nullable = false)
    private Long exchangeId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "participation_id", nullable = true)
    private Long participationId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "action_code", nullable = false, length = 30)
    private String actionCode;

    @Column(name = "detail", nullable = false, length = 1000)
    private String detail;
}
