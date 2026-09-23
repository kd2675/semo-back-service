package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "mentoring_enrollment")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MentoringEnrollment extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "mentoring_enrollment_id")
    private Long mentoringEnrollmentId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "mentoring_program_id", nullable = false)
    private Long mentoringProgramId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

    @Column(name = "member_name", nullable = false, length = 100)
    private String memberName;

    @Column(name = "role_code", nullable = false, length = 20)
    private String roleCode;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    public void withdraw() {
        statusCode = "WITHDRAWN";
    }
}
