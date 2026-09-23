package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "locker_event")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Immutable
public class LockerEvent extends CommonDateEntity {
    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "locker_event_id")
    private Long lockerEventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "locker_allocation_id", nullable = true)
    private Long lockerAllocationId;

    @Column(name = "locker_resource_id", nullable = true)
    private Long lockerResourceId;

    @Column(name = "source_event_id", nullable = true)
    private Long sourceEventId;

    @Column(name = "actor_club_profile_id", nullable = false)
    private Long actorClubProfileId;

    @Column(name = "claimant_club_profile_id", nullable = true)
    private Long claimantClubProfileId;

    @Column(name = "action_code", nullable = false, length = 30)
    private String actionCode;

    @Column(name = "from_status_code", nullable = false, length = 30)
    private String fromStatusCode;

    @Column(name = "to_status_code", nullable = false, length = 30)
    private String toStatusCode;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "member_name", nullable = false, length = 100)
    private String memberName;

    @Column(name = "resource_label", nullable = false, length = 80)
    private String resourceLabel;

    @Column(name = "location", nullable = false, length = 200)
    private String location;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "pickup_instructions", nullable = false, length = 2000)
    private String pickupInstructions;

    @Column(name = "resource_active", nullable = true)
    private Boolean resourceActive;

    @Column(name = "resource_version", nullable = true)
    private Integer resourceVersion;

    @Column(name = "queued_at", nullable = true)
    private LocalDateTime queuedAt;

    @Column(name = "offer_due_at", nullable = true)
    private LocalDateTime offerDueAt;

    @Column(name = "proposed_ends_on", nullable = true)
    private LocalDate proposedEndsOn;

    @Column(name = "assigned_at", nullable = true)
    private LocalDateTime assignedAt;

    @Column(name = "before_ends_on", nullable = true)
    private LocalDate beforeEndsOn;

    @Column(name = "after_ends_on", nullable = true)
    private LocalDate afterEndsOn;

    @Column(name = "before_requested_ends_on", nullable = true)
    private LocalDate beforeRequestedEndsOn;

    @Column(name = "after_requested_ends_on", nullable = true)
    private LocalDate afterRequestedEndsOn;

    @Column(name = "row_version", nullable = false)
    private int version;
}
