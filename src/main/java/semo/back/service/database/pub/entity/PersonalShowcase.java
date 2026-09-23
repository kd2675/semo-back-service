package semo.back.service.database.pub.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "personal_showcase")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class PersonalShowcase extends CommonDateEntity {
    @Id
    @Column(name = "profile_id")
    private Long profileId;

    @Column(name = "featured_challenge_ids", nullable = false, length = 200)
    private String featuredChallengeIds;

    @Column(name = "goal_challenge_id", length = 60)
    private String goalChallengeId;

    public void update(String featuredIds, String goalId) {
        featuredChallengeIds = featuredIds;
        goalChallengeId = goalId;
    }
}
