package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "qa_answer")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class QaAnswer extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "answer_id")
    private Long answerId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "author_profile_id", nullable = false)
    private Long authorProfileId;

    @Column(name = "author_name", nullable = false, length = 100)
    private String authorName;

    @Column(name = "body", nullable = false, length = 5000)
    private String body;

    @Column(name = "accepted_once", nullable = false)
    private boolean acceptedOnce;

    @Column(name = "hidden", nullable = false)
    private boolean hidden;

    @Column(name = "moderation_reason", nullable = false, length = 1000)
    private String moderationReason;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "revision", nullable = false)
    private Long revision;

    public void edit(String body) {
        this.body = body;
        revision++;
    }

    public void accept() {
        acceptedOnce = true;
        revision++;
    }

    public void moderate(boolean hidden, String reason) {
        this.hidden = hidden;
        moderationReason = reason;
        revision++;
    }

    public void delete() {
        deleted = true;
        revision++;
    }
}
