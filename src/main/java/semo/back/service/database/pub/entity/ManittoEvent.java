package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "manitto_event",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_manitto_event_0",
                    columnNames = {"manitto_id", "request_key"})
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ManittoEvent extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "manitto_id", nullable = false)
    private Long manittoId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "event_type", nullable = false, length = 20)
    private String eventType;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;
}
