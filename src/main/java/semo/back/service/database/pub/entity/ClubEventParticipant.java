package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "club_event_participant",
        uniqueConstraints =
                @jakarta.persistence.UniqueConstraint(
                        name = "uk_club_event_participant_event_profile",
                        columnNames = {"event_id", "club_profile_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ClubEventParticipant extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "club_event_participant_id")
    private Long clubEventParticipantId;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

    @Column(name = "participation_status", nullable = false, length = 20)
    private String participationStatus;

    @Column(name = "waitlist_order")
    private Long waitlistOrder;

    @Column(name = "waitlisted_at")
    private LocalDateTime waitlistedAt;

    public void respond(String status, Long order, LocalDateTime queuedAt) {
        participationStatus = status;

        if (order != null) {
            waitlistOrder = order;
            waitlistedAt = queuedAt;
        }

        if (!"GOING".equals(status)) {
            checkedInAt = null;
            attendanceStatus = null;
            verifiedByClubProfileId = null;
            attendanceNote = null;
        }
    }

    public void checkInByQr(LocalDateTime at, Long issuer) {
        checkedInAt = at;
        attendanceStatus = "PRESENT";
        verifiedByClubProfileId = issuer;
        attendanceNote = "현장 QR 본인 확인";
    }

    @Column(name = "checked_in_at")
    private LocalDateTime checkedInAt;

    @Column(name = "attendance_status", length = 20)
    private String attendanceStatus;

    @Column(name = "verified_by_club_profile_id")
    private Long verifiedByClubProfileId;

    @Column(name = "attendance_note", length = 500)
    private String attendanceNote;
}
