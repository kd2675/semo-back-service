package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "raffle_round",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_raffle_round_number",
                        columnNames = {"raffle_id", "round_number"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class RaffleRound extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "round_id")
    private Long roundId;

    @Column(name = "raffle_id", nullable = false)
    private Long raffleId;

    @Column(name = "round_number", nullable = false)
    private Integer roundNumber;

    @Column(name = "reason", nullable = false, length = 1000)
    private String reason;

    @Column(name = "eligible_count", nullable = false)
    private Integer eligibleCount;

    @Column(name = "selected_count", nullable = false)
    private Integer selectedCount;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;
}
