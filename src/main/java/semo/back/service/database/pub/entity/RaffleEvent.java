package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "raffle_event",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_raffle_event_request",
                        columnNames = {"raffle_id", "request_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class RaffleEvent extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id")
    private Long eventId;

    @Column(name = "raffle_id", nullable = false)
    private Long raffleId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "event_type", nullable = false, length = 30)
    private String eventType;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;
}
