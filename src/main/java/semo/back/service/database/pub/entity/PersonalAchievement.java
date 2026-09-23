package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** Account-owned, append-only award. Source records and club membership are deliberately not foreign keys. */
@Entity
@Table(
        name = "personal_achievement",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_personal_achievement_owner_challenge",
                        columnNames = {"profile_id", "challenge_id"}))
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PersonalAchievement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "personal_achievement_id")
    private Long personalAchievementId;

    @Column(name = "profile_id", nullable = false, updatable = false)
    private Long profileId;

    @Column(name = "challenge_id", nullable = false, updatable = false, length = 60)
    private String challengeId;

    @Column(nullable = false, updatable = false, length = 100)
    private String title;

    @Column(nullable = false, updatable = false, length = 1000)
    private String description;

    @Column(name = "reward_type", nullable = false, updatable = false, length = 20)
    private String rewardType;

    @Column(nullable = false, updatable = false, length = 30)
    private String category;

    @Column(name = "metric_key", nullable = false, updatable = false, length = 40)
    private String metricKey;

    @Column(name = "earned_value", nullable = false, updatable = false)
    private long earnedValue;

    @Column(name = "target_value", nullable = false, updatable = false)
    private long targetValue;

    @Column(nullable = false, updatable = false, length = 20)
    private String unit;

    @Column(nullable = false, updatable = false)
    private int tier;

    @Column(name = "evidence_label", nullable = false, updatable = false, length = 150)
    private String evidenceLabel;

    @Column(name = "criteria_version", nullable = false, updatable = false)
    private int criteriaVersion;

    @Column(name = "earned_at", nullable = false, updatable = false)
    private LocalDateTime earnedAt;

    public PersonalAchievement(
            Long profileId,
            String challengeId,
            String title,
            String description,
            String rewardType,
            String category,
            String metricKey,
            long earnedValue,
            long targetValue,
            String unit,
            int tier,
            String evidenceLabel,
            LocalDateTime earnedAt) {
        if (targetValue <= 0 || earnedValue < targetValue) {
            throw new IllegalArgumentException("Unfulfilled achievement cannot be awarded");
        }

        this.profileId = profileId;
        this.challengeId = challengeId;
        this.title = title;
        this.description = description;
        this.rewardType = rewardType;
        this.category = category;
        this.metricKey = metricKey;
        this.earnedValue = earnedValue;
        this.targetValue = targetValue;
        this.unit = unit;
        this.tier = tier;
        this.evidenceLabel = evidenceLabel;
        this.criteriaVersion = 1;
        this.earnedAt = earnedAt;
    }
}
