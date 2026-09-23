package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "qa_question",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_qa_question_request",
                        columnNames = {"club_id", "author_profile_id", "request_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class QaQuestion extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "question_id")
    private Long questionId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "author_profile_id", nullable = false)
    private Long authorProfileId;

    @Column(name = "author_name", nullable = false, length = 100)
    private String authorName;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "body", nullable = false, length = 5000)
    private String body;

    @Column(name = "status_code", nullable = false, length = 12)
    private String statusCode;

    @Column(name = "accepted_answer_id", nullable = true)
    private Long acceptedAnswerId;

    @Column(name = "discussion_started", nullable = false)
    private boolean discussionStarted;

    @Column(name = "hidden", nullable = false)
    private boolean hidden;

    @Column(name = "moderation_reason", nullable = false, length = 1000)
    private String moderationReason;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "revision", nullable = false)
    private Long revision;

    public void edit(String title, String body) {
        this.title = title;
        this.body = body;
    }

    public void startDiscussion() {
        discussionStarted = true;
    }

    public void resolve(Long answerId) {
        statusCode = "RESOLVED";
        acceptedAnswerId = answerId;
        discussionStarted = true;
    }

    public void reopen() {
        statusCode = "OPEN";
        acceptedAnswerId = null;
        discussionStarted = true;
    }

    public void moderate(boolean hidden, String reason) {
        this.hidden = hidden;
        moderationReason = reason;
    }

    public void delete() {
        deleted = true;
    }

    // Every write holds the owning question lock (creation holds the club lock).
    public void touch() {
        revision++;
    }
}
