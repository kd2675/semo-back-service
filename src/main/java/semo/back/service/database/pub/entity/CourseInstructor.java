package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "course_instructor")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CourseInstructor extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "instructor_id", nullable = false)
    private Long instructorId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "cohort_id", nullable = false)
    private Long cohortId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "introduction", nullable = false, length = 1000)
    private String introduction;

    // 공개용으로 직접 입력한 연락처만 제공하며 기존 비공개 연락처는 사용하지 않는다.
    @Builder.Default
    @Column(name = "public_contact_text", nullable = false, length = 200)
    private String publicContactText = "";

    @Column(name = "contact_text", nullable = false, length = 200)
    private String contactText;

    @Column(name = "bank_name", nullable = false, length = 100)
    private String bankName;

    @Column(name = "account_number", nullable = false, length = 100)
    private String accountNumber;

    @Column(name = "account_holder", nullable = false, length = 100)
    private String accountHolder;

    @Column(name = "assigned_at", nullable = false)
    private LocalDateTime assignedAt;

    @Column(name = "ended_at", nullable = true)
    private LocalDateTime endedAt;
}
