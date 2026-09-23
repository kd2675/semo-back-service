package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "club_rule",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_club_rule_request",
                        columnNames = {"club_id", "request_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ClubRule extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "rule_id")
    private Long ruleId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "draft_title", nullable = false, length = 200)
    private String draftTitle;

    @Column(name = "draft_content", nullable = false, columnDefinition = "LONGTEXT")
    private String draftContent;

    @Column(name = "draft_reason", nullable = false, length = 1000)
    private String draftReason;

    @Column(name = "draft_effective_date", nullable = false)
    private LocalDate draftEffectiveDate;

    @Column(name = "draft_acknowledgement_required", nullable = false)
    private boolean draftAcknowledgementRequired;

    @Column(name = "draft_pending", nullable = false)
    private boolean draftPending;

    @Column(name = "last_version", nullable = false)
    private int lastVersion;

    @Column(name = "archived_at")
    private LocalDateTime archivedAt;

    @Column(name = "archive_reason", length = 1000)
    private String archiveReason;

    @Column(name = "updated_by_club_profile_id", nullable = false)
    private Long updatedByClubProfileId;

    @Column(name = "action_at")
    private LocalDateTime actionAt;

    @Version
    @Column(name = "revision", nullable = false)
    private Long revision;

    public void edit(
            String title,
            String content,
            String reason,
            LocalDate date,
            boolean required,
            Long actor) {
        draftTitle = title;
        draftContent = content;
        draftReason = reason;
        draftEffectiveDate = date;
        draftAcknowledgementRequired = required;
        draftPending = true;
        updatedByClubProfileId = actor;
    }

    public void publish(Long actor) {
        lastVersion++;
        draftPending = false;
        updatedByClubProfileId = actor;
    }

    public void touch(Long actor) {
        updatedByClubProfileId = actor;
        actionAt = LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul"));
    }

    public void archive(String reason, Long actor, LocalDateTime now) {
        archivedAt = now;
        archiveReason = reason;
        updatedByClubProfileId = actor;
    }
}
