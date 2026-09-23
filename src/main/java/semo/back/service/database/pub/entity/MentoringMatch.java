package semo.back.service.database.pub.entity;

import java.time.LocalDate;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "mentoring_match")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MentoringMatch extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "mentoring_match_id")
    private Long mentoringMatchId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "mentoring_program_id", nullable = false)
    private Long mentoringProgramId;

    @Column(name = "mentor_enrollment_id", nullable = false)
    private Long mentorEnrollmentId;

    @Column(name = "mentee_enrollment_id", nullable = false)
    private Long menteeEnrollmentId;

    @Column(name = "mentor_club_profile_id", nullable = false)
    private Long mentorClubProfileId;

    @Column(name = "mentee_club_profile_id", nullable = false)
    private Long menteeClubProfileId;

    @Column(name = "mentor_name", nullable = false, length = 100)
    private String mentorName;

    @Column(name = "mentee_name", nullable = false, length = 100)
    private String menteeName;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "mentor_accepted", nullable = false)
    private boolean mentorAccepted;

    @Column(name = "mentee_accepted", nullable = false)
    private boolean menteeAccepted;

    @Column(name = "response_due_date", nullable = false)
    private LocalDate responseDueDate;

    public void accept(boolean mentor) {
        if (mentor) {
            mentorAccepted = true;
        } else {
            menteeAccepted = true;
        }

        if (mentorAccepted && menteeAccepted) {
            statusCode = "ACTIVE";
        }
    }

    public void close(String status) {
        statusCode = status;
    }
}
