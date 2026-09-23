package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "survey_response",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_survey_respondent",
                        columnNames = {"survey_id", "club_profile_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class SurveyResponse extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "response_id")
    private Long responseId;

    @Column(name = "survey_id", nullable = false)
    private Long surveyId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

    @Column(name = "member_name", nullable = false, length = 100)
    private String memberName;

    @Column(name = "revision", nullable = false)
    private Long revision;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;

    public void submit(String name, String key, String hash, LocalDateTime now) {
        memberName = name;
        requestKey = key;
        requestHash = hash;
        submittedAt = now;
        revision++;
    }
}
