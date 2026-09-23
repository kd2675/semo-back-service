package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "wheel_event",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_wheel_event_request",
                    columnNames = {"wheel_id", "request_key"}),
            @UniqueConstraint(
                    name = "uk_wheel_event_number",
                    columnNames = {"wheel_id", "spin_number"})
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class WheelEvent extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id")
    private Long eventId;

    @Column(name = "wheel_id", nullable = false)
    private Long wheelId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "event_type", nullable = false, length = 12)
    private String eventType;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "candidates_json", nullable = false, columnDefinition = "text")
    private String candidatesJson;

    @Column(name = "wheel_revision", nullable = false)
    private Long wheelRevision;

    @Column(name = "spin_number", nullable = true)
    private Long spinNumber;

    @Column(name = "selected_index", nullable = true)
    private Integer selectedIndex;
}
