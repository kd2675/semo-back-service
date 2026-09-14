package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "maintenance_event")
@org.hibernate.annotations.Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class MaintenanceEvent extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "maintenance_event_id")
    private Long maintenanceEventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "maintenance_ticket_id", nullable = false)
    private Long maintenanceTicketId;

    @Column(name = "action_code", nullable = false, length = 30)
    private String actionCode;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "from_status_code", nullable = false, length = 30)
    private String fromStatusCode;

    @Column(name = "to_status_code", nullable = false, length = 30)
    private String toStatusCode;

    @Column(name = "assignee_club_profile_id", nullable = true)
    private Long assigneeClubProfileId;

    @Column(name = "assignee_name", nullable = false, length = 100)
    private String assigneeName;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "row_version", nullable = false)
    private int version;

}
