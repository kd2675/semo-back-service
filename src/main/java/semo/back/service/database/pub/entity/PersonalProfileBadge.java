package semo.back.service.database.pub.entity;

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

/** Explicit public profile decorations; independent of private trophy displays and join consent. */
@Entity
@Table(
        name = "personal_profile_badge",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_profile_badge_slot",
                    columnNames = {"profile_id", "display_order"}),
            @UniqueConstraint(
                    name = "uk_profile_badge_challenge",
                    columnNames = {"profile_id", "challenge_id"})
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PersonalProfileBadge {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "personal_profile_badge_id")
    private Long personalProfileBadgeId;

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "challenge_id", nullable = false, length = 60)
    private String challengeId;

    public PersonalProfileBadge(Long profileId, int displayOrder, String challengeId) {
        this.profileId = profileId;
        this.displayOrder = displayOrder;
        this.challengeId = challengeId;
    }
}
