package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "raffle_entry",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_raffle_entry_member",
                        columnNames = {"raffle_id", "club_profile_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class RaffleEntry extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "entry_id")
    private Long entryId;

    @Column(name = "raffle_id", nullable = false)
    private Long raffleId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "entered", nullable = false)
    private boolean entered;

    @Column(name = "revision", nullable = false)
    private Long revision;

    public void enter(String name) {
        entered = true;
        displayName = name;
        revision++;
    }

    public void withdraw() {
        entered = false;
        revision++;
    }
}
