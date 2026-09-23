package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "qa_event",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_qa_event_request",
                        columnNames = {"question_id", "request_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class QaEvent extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id")
    private Long eventId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "event_type", nullable = false, length = 30)
    private String eventType;

    @Column(name = "answer_id", nullable = true)
    private Long answerId;

    @Column(name = "note", nullable = false, length = 3000)
    private String note;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;
}
