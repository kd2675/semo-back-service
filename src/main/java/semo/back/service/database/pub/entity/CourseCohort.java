package semo.back.service.database.pub.entity;

import java.math.BigDecimal;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "course_cohort")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CourseCohort extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "cohort_id", nullable = false)
    private Long cohortId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "cohort_label", nullable = false, length = 80)
    private String cohortLabel;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "status_code", nullable = false, length = 24)
    private String statusCode;

    @Column(name = "capacity", nullable = false)
    private Integer capacity;

    @Column(name = "tuition_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal tuitionAmount;

    @Column(name = "tuition_instructions", nullable = false, length = 2000)
    private String tuitionInstructions;

    @Column(name = "attendance_percent", nullable = false)
    // 이전 스키마의 필수 컬럼 호환값이며 수강·수료 판단에는 사용하지 않는다.
    @Builder.Default
    private Integer attendancePercent = 0;

    @Builder.Default
    @Column(name = "recruitment_open", nullable = false)
    private Boolean recruitmentOpen = false;

    @Column(name = "revision", nullable = false)
    private Long revision;
}
