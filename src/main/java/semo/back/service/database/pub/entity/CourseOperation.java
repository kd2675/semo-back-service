package semo.back.service.database.pub.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.math.BigDecimal;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "course_operation",
        uniqueConstraints = {@UniqueConstraint(columnNames = {"club_id", "request_key"})})
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CourseOperation extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "operation_id", nullable = false)
    private Long operationId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "cohort_id", nullable = false)
    private Long cohortId;

    @Column(name = "request_key", nullable = false, length = 36)
    private String requestKey;

    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;

    @Column(name = "actor_profile_id", nullable = false)
    private Long actorProfileId;
}
