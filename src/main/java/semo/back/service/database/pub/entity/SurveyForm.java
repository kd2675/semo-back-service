package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "survey_form",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_survey_request",
                        columnNames = {"club_id", "request_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class SurveyForm extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "survey_id")
    private Long surveyId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", nullable = false, length = 3000)
    private String description;

    @Column(name = "status_code", nullable = false, length = 10)
    private String statusCode;

    @Column(name = "created_by_club_profile_id", nullable = false)
    private Long createdByClubProfileId;

    @Column(name = "published_at", nullable = true)
    private LocalDateTime publishedAt;

    @Column(name = "closed_at", nullable = true)
    private LocalDateTime closedAt;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "revision", nullable = false)
    private Long revision;

    public void edit(String title, String description) {
        this.title = title;
        this.description = description;
    }

    public void transition(String status, LocalDateTime now) {
        statusCode = status;

        if ("OPEN".equals(status)) {
            publishedAt = now;
        } else {
            closedAt = now;
        }
    }

    public void delete() {
        deleted = true;
    }

    public void touch() {
        revision++;
    }
}
