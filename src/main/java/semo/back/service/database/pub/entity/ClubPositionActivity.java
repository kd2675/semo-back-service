package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(
        name = "club_position_activity",
        indexes =
                @Index(
                        name = "idx_position_activity_feed",
                        columnList = "club_id,club_position_id,club_position_activity_id"))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ClubPositionActivity {
    @Column(name = "actor_mode", length = 10)
    private String actorMode;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long clubPositionActivityId;

    @Column(nullable = false)
    private Long clubId;

    @Column(nullable = false)
    private Long clubPositionId;

    private Long assignmentHistoryId;
    private Long actorClubProfileId;

    @Column(nullable = false, length = 100)
    private String actorName;

    @Column(nullable = false, length = 100)
    private String positionName;

    @Column(nullable = false, length = 50)
    private String featureKey;

    @Column(nullable = false, length = 100)
    private String actionCode;

    @Column(nullable = false, length = 100)
    private String subject;

    @Column(nullable = false, length = 500)
    private String detailText;

    private Long todoItemId;

    @Column(length = 30)
    private String resourceType;

    private Long resourceId;
    private Integer resourceVersion;

    @Column(nullable = false)
    private LocalDateTime occurredAt;
}
