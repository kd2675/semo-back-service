package semo.back.service.database.pub.entity;

import jakarta.persistence.*;

import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "guest_audit")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class GuestAudit extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id", nullable = false)
    private Long auditId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "session_id", nullable = true)
    private Long sessionId;

    @Column(name = "application_id", nullable = true)
    private Long applicationId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "action_code", nullable = false, length = 40)
    private String actionCode;

    @Column(name = "detail", nullable = false, length = 3000)
    private String detail;
}
