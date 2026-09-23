package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "club_handover_history")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ClubHandoverHistory {
    @Column(name = "references_json", columnDefinition = "TEXT")
    private String referencesJson;

    @jakarta.persistence.Column(name = "actor_mode", length = 10, updatable = false)
    private String actorMode;

    @jakarta.persistence.PrePersist
    private void captureUsageMode() {
        actorMode = semo.back.service.feature.activity.biz.ClubUsageContext.currentMode();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long clubHandoverHistoryId;

    @Column(nullable = false)
    private Long clubId;

    @Column(nullable = false)
    private Long clubHandoverNoteId;

    private Long clubPositionId;
    private Long assignedClubProfileId;
    private Long fromTermId;
    private Long toTermId;

    @Column(nullable = false)
    private long revision;

    @Column(nullable = false, length = 30)
    private String actionCode;

    @Column(nullable = false, length = 20)
    private String statusCode;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(length = 200)
    private String positionName;

    @Column(length = 200)
    private String assignedName;

    @Column(nullable = false)
    private Long actorClubProfileId;

    @Column(nullable = false, length = 200)
    private String actorName;

    @Column(length = 1000)
    private String reason;

    private LocalDateTime dueAt;

    @Column(nullable = false)
    private LocalDateTime recordedAt;
}
