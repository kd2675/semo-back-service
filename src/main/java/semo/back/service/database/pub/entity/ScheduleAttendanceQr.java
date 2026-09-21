package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "schedule_attendance_qr")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ScheduleAttendanceQr extends CommonDateEntity {
    @Id
    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "issuer_profile_id", nullable = false)
    private Long issuerProfileId;

    @Column(name = "expires_at", nullable = false)
    private java.time.LocalDateTime expiresAt;

    public void issue(String hash, Long issuer, java.time.LocalDateTime expires) {
        tokenHash = hash;
        issuerProfileId = issuer;
        expiresAt = expires;
    }

    public void revoke(java.time.LocalDateTime now) {
        expiresAt = now;
    }
}
