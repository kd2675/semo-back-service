package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "manitto_campaign",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_manitto_campaign_0",
                    columnNames = {"club_id", "request_key"})
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ManittoCampaign extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "manitto_id", nullable = false)
    private Long manittoId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", nullable = false, length = 3000)
    private String description;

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

    public void touch() {
        revision++;
    }

    public void transition(String status) {
        statusCode = status;
        revision++;
    }
}
