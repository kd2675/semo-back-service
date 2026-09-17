package semo.back.service.database.pub.entity;

import jakarta.persistence.*;

import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "guest_application",
        uniqueConstraints = {
            @UniqueConstraint(columnNames = {"session_id", "profile_id"}),
            @UniqueConstraint(columnNames = {"club_id", "request_key"})
        })
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class GuestApplication extends CommonDateEntity {
    @Column(name = "event_id")
    private Long eventId;

    @Column(name = "event_title", length = 200)
    private String eventTitle;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "application_id", nullable = false)
    private Long applicationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "session_id")
    private Long sessionId;

    @Column(name = "profile_id")
    private Long profileId;

    @Column(name = "guest_contact", length = 100)
    private String guestContact;

    @Column(name = "request_key", length = 36)
    private String requestKey;

    @Column(name = "starts_at")
    private java.time.LocalDateTime startsAt;

    @Column(name = "ends_at")
    private java.time.LocalDateTime endsAt;

    @Column(name = "meeting_guide", length = 2000)
    private String meetingGuide;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "message", nullable = false, length = 1000)
    private String message;

    @Column(name = "status_code", nullable = false, length = 24)
    private String statusCode;

    @Column(name = "submitted_at", nullable = false)
    private java.time.LocalDateTime submittedAt;

    @Column(name = "inviter_profile_id", nullable = true)
    private Long inviterProfileId;

    @Column(name = "submitted_by_profile_id")
    private Long submittedByProfileId;

    @Column(name = "submitted_by_name", length = 100)
    private String submittedByName;

    @Column(name = "review_reason", nullable = false, length = 1000)
    private String reviewReason;

    @Column(name = "waitlist_order", nullable = true)
    private Long waitlistOrder;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
