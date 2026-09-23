package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "locker_allocation")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class LockerAllocation extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "locker_allocation_id")
    private Long lockerAllocationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "claimant_club_profile_id", nullable = false)
    private Long claimantClubProfileId;

    @Column(name = "member_name", nullable = false, length = 100)
    private String memberName;

    @Column(name = "request_note", nullable = false, length = 1000)
    private String requestNote;

    @Column(name = "queued_at", nullable = false)
    private LocalDateTime queuedAt;

    @Column(name = "status_code", nullable = false, length = 30)
    private String statusCode;

    @Column(name = "row_version", nullable = false)
    private int version;

    @Column(name = "locker_resource_id", nullable = true)
    private Long lockerResourceId;

    @Column(name = "resource_label", nullable = false, length = 80)
    private String resourceLabel;

    @Column(name = "location", nullable = false, length = 200)
    private String location;

    @Column(name = "pickup_instructions", nullable = false, length = 2000)
    private String pickupInstructions;

    @Column(name = "offer_due_at", nullable = true)
    private LocalDateTime offerDueAt;

    @Column(name = "proposed_ends_on", nullable = true)
    private LocalDate proposedEndsOn;

    @Column(name = "assigned_at", nullable = true)
    private LocalDateTime assignedAt;

    @Column(name = "ends_on", nullable = true)
    private LocalDate endsOn;

    @Column(name = "requested_ends_on", nullable = true)
    private LocalDate requestedEndsOn;

    public void incrementVersion() {
        version++;
    }

    public void transition(String state) {
        statusCode = state;
    }

    public void offer(LockerResource resource, LocalDateTime deadline, LocalDate proposed) {
        lockerResourceId = resource.getLockerResourceId();
        resourceLabel = resource.getResourceLabel();
        location = resource.getLocation();
        pickupInstructions = resource.getPickupInstructions();
        offerDueAt = deadline;
        proposedEndsOn = proposed;
        statusCode = "OFFERED";
    }

    public void accept(LocalDateTime now) {
        assignedAt = now;
        endsOn = proposedEndsOn;
        statusCode = "ASSIGNED";
    }

    public void requestRenewal(LocalDate proposed) {
        requestedEndsOn = proposed;
        statusCode = "RENEWAL_PENDING";
    }

    public void finishRenewal(boolean approved) {
        if (approved) {
            endsOn = requestedEndsOn;
        }

        requestedEndsOn = null;
        statusCode = "ASSIGNED";
    }

    public void requestReturn() {
        requestedEndsOn = null;
        statusCode = "RETURN_PENDING";
    }
}
