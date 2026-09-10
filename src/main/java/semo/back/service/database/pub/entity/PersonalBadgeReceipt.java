package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** Presentation receipt is separate from the immutable acquisition snapshot. */
@Entity
@Table(name = "personal_badge_receipt")
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PersonalBadgeReceipt {
    @Id
    @Column(name = "personal_achievement_id", updatable = false)
    private Long personalAchievementId;

    @Column(name = "viewed_at", nullable = false, updatable = false)
    private LocalDateTime viewedAt;

    public PersonalBadgeReceipt(Long personalAchievementId, LocalDateTime viewedAt) {
        this.personalAchievementId = personalAchievementId;
        this.viewedAt = viewedAt;
    }
}
