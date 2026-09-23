package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "space_reservation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class SpaceReservation extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "space_reservation_id")
    private Long spaceReservationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "reservation_space_id", nullable = false)
    private Long reservationSpaceId;

    @Column(name = "requester_club_profile_id", nullable = false)
    private Long requesterClubProfileId;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    @Column(name = "purpose", nullable = false, length = 500)
    private String purpose;

    @Column(name = "review_note", length = 500)
    private String reviewNote;

    @Column(name = "processed_by_club_profile_id")
    private Long processedByClubProfileId;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    public void transition(String status, String note, Long actorId) {
        this.statusCode = status;
        this.reviewNote = note;
        this.processedByClubProfileId = actorId;
        this.processedAt = LocalDateTime.now();
    }
}
