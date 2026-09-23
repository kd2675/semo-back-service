package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "club_rule_version",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_club_rule_version",
                        columnNames = {"rule_id", "version_number"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ClubRuleVersion extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "rule_version_id")
    private Long ruleVersionId;

    @Column(name = "rule_id", nullable = false, updatable = false)
    private Long ruleId;

    @Column(name = "club_id", nullable = false, updatable = false)
    private Long clubId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Column(name = "title", nullable = false, length = 200, updatable = false)
    private String title;

    @Column(name = "content", nullable = false, columnDefinition = "LONGTEXT", updatable = false)
    private String content;

    @Column(name = "change_reason", nullable = false, length = 1000, updatable = false)
    private String changeReason;

    @Column(name = "effective_date", nullable = false, updatable = false)
    private LocalDate effectiveDate;

    @Column(name = "acknowledgement_required", nullable = false, updatable = false)
    private boolean acknowledgementRequired;

    @Column(name = "published_by_club_profile_id", nullable = false, updatable = false)
    private Long publishedByClubProfileId;

    @Column(name = "publisher_name", nullable = false, length = 100, updatable = false)
    private String publisherName;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancel_reason", length = 1000)
    private String cancelReason;

    @Column(name = "cancelled_by_club_profile_id")
    private Long cancelledByClubProfileId;

    public void cancel(String reason, Long actor, LocalDateTime now) {
        cancelReason = reason;
        cancelledAt = now;
        cancelledByClubProfileId = actor;
    }
}
