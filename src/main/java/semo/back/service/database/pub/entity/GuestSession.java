package semo.back.service.database.pub.entity;

import jakarta.persistence.*;

import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "guest_session",
        uniqueConstraints = @UniqueConstraint(columnNames = {"club_id", "request_key"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class GuestSession extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "description", nullable = false, length = 3000)
    private String description;

    @Column(name = "starts_at", nullable = false)
    private java.time.LocalDateTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private java.time.LocalDateTime endsAt;

    @Column(name = "deadline_at", nullable = false)
    private java.time.LocalDateTime deadlineAt;

    @Column(name = "capacity", nullable = false)
    private Integer capacity;

    @Column(name = "location_summary", nullable = false, length = 200)
    private String locationSummary;

    @Column(name = "meeting_guide", nullable = false, length = 2000)
    private String meetingGuide;

    @Column(name = "preparation", nullable = false, length = 2000)
    private String preparation;

    @Column(name = "fee_guide", nullable = false, length = 1000)
    private String feeGuide;

    @Column(name = "public_recruitment", nullable = false)
    private boolean publicRecruitment;

    @Column(name = "status_code", nullable = false, length = 24)
    private String statusCode;

    @Column(name = "revision", nullable = false)
    private Long revision;

    @Column(name = "next_waitlist_order", nullable = false)
    private Long nextWaitlistOrder;
}
