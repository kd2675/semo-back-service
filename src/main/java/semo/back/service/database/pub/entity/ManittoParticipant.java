package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "manitto_participant",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_manitto_participant_0",
                    columnNames = {"manitto_id", "profile_id"}),
            @UniqueConstraint(
                    name = "uk_manitto_participant_1",
                    columnNames = {"manitto_id", "target_profile_id"})
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ManittoParticipant extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "participant_id", nullable = false)
    private Long participantId;

    @Column(name = "manitto_id", nullable = false)
    private Long manittoId;

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "target_profile_id", nullable = true)
    private Long targetProfileId;

    @Column(name = "confirmed", nullable = false)
    private boolean confirmed;

    public void enroll(String name) {
        active = true;
        displayName = name;
    }

    public void withdraw() {
        active = false;
    }

    public void assign(Long target) {
        targetProfileId = target;
    }

    public void confirm() {
        confirmed = true;
    }
}
