package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "help_event",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_help_event_request",
                        columnNames = {"help_request_id", "request_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class HelpEvent extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "help_request_id", nullable = false)
    private Long helpRequestId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "event_type", nullable = false, length = 30)
    private String eventType;

    @Column(name = "offer_id", nullable = true)
    private Long offerId;

    @Column(name = "note", nullable = false, length = 2000)
    private String note;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;
}
