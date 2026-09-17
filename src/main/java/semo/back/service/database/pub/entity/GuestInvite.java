package semo.back.service.database.pub.entity;

import jakarta.persistence.*;

import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "guest_invite", uniqueConstraints = @UniqueConstraint(columnNames = {"token_hash"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class GuestInvite extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "invite_id", nullable = false)
    private Long inviteId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "inviter_profile_id", nullable = false)
    private Long inviterProfileId;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private java.time.LocalDateTime expiresAt;

    @Column(name = "claimed_profile_id", nullable = true)
    private Long claimedProfileId;

    @Column(name = "revoked", nullable = false)
    private boolean revoked;
}
