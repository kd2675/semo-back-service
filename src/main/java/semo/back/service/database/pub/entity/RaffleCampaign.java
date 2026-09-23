package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "raffle_campaign",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_raffle_campaign_request",
                        columnNames = {"club_id", "request_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class RaffleCampaign extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "raffle_id")
    private Long raffleId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "prize_description", nullable = false, length = 3000)
    private String prizeDescription;

    @Column(name = "rules", nullable = false, length = 3000)
    private String rules;

    @Column(name = "winner_count", nullable = false)
    private Integer winnerCount;

    @Column(name = "status_code", nullable = false, length = 12)
    private String statusCode;

    @Column(name = "revision", nullable = false)
    private Long revision;

    @Column(name = "created_by_profile_id", nullable = false)
    private Long createdByProfileId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "published_at", nullable = true)
    private LocalDateTime publishedAt;

    @Column(name = "closed_at", nullable = true)
    private LocalDateTime closedAt;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    public void edit(String title, String prize, String rules, Integer count) {
        this.title = title;
        prizeDescription = prize;
        this.rules = rules;
        winnerCount = count;
        revision++;
    }

    public void transition(String status, LocalDateTime now) {
        statusCode = status;
        revision++;

        if (status.equals("OPEN")) {
            publishedAt = now;
        }

        if (status.equals("CLOSED")) {
            closedAt = now;
        }
    }

    public void touch() {
        revision++;
    }

    public void delete() {
        deleted = true;
        revision++;
    }
}
