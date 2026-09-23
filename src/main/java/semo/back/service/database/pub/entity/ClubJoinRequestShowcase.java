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
@Table(name = "club_join_request_showcase")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ClubJoinRequestShowcase extends CommonDateEntity {
    @Id
    @Column(name = "club_join_request_id")
    private Long clubJoinRequestId;

    @Column(name = "shared_challenge_ids", nullable = false, length = 200)
    private String sharedChallengeIds;

    @Column(name = "share_activity_summary", nullable = false)
    private boolean shareActivitySummary;

    public void update(String ids, boolean summary) {
        sharedChallengeIds = ids;
        shareActivitySummary = summary;
    }
}
