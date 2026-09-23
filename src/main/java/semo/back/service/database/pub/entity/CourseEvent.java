package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.math.BigDecimal;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "course_event")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CourseEvent extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "cohort_id", nullable = false)
    private Long cohortId;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    @Column(name = "action_code", nullable = false, length = 40)
    private String actionCode;

    @Column(name = "subject_id", nullable = true)
    private Long subjectId;

    @Column(name = "detail_text", nullable = false, length = 2000)
    private String detailText;

    @Column(name = "private_event", nullable = false)
    private boolean privateEvent;
}
