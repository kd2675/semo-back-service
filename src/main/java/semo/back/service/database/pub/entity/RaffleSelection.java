package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "raffle_selection",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_raffle_selection_entry",
                        columnNames = {"raffle_id", "entry_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class RaffleSelection extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "selection_id")
    private Long selectionId;

    @Column(name = "raffle_id", nullable = false)
    private Long raffleId;

    @Column(name = "round_id", nullable = false)
    private Long roundId;

    @Column(name = "entry_id", nullable = false)
    private Long entryId;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "slot_number", nullable = false)
    private Integer slotNumber;

    @Column(name = "current_winner", nullable = false)
    private boolean currentWinner;

    @Column(name = "replaces_selection_id", nullable = true)
    private Long replacesSelectionId;

    @Column(name = "confirmed_at", nullable = true)
    private LocalDateTime confirmedAt;

    public void replace() {
        currentWinner = false;
    }

    public void confirm(LocalDateTime now) {
        confirmedAt = now;
    }
}
