package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "maintenance_ticket")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class MaintenanceTicket extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "maintenance_ticket_id")
    private Long maintenanceTicketId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "maintenance_facility_id", nullable = false)
    private Long maintenanceFacilityId;

    @Column(name = "facility_name", nullable = false, length = 120)
    private String facilityName;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "description", nullable = false, length = 1000)
    private String description;

    @Column(name = "status_code", nullable = false, length = 30)
    private String statusCode;

    @Column(name = "reporter_club_profile_id", nullable = false)
    private Long reporterClubProfileId;

    @Column(name = "reporter_name", nullable = false, length = 100)
    private String reporterName;

    @Column(name = "assignee_club_profile_id", nullable = true)
    private Long assigneeClubProfileId;

    @Column(name = "assignee_name", nullable = false, length = 100)
    private String assigneeName;

    @Column(name = "row_version", nullable = false)
    private int version;

    public void transition(String status, Long assigneeId, String assigneeName) {
        if (version == Integer.MAX_VALUE) {
            throw new IllegalStateException("Ticket version exhausted");
        }

        this.statusCode = status;
        this.assigneeClubProfileId = assigneeId;
        this.assigneeName = assigneeName;
        this.version++;
    }
}
