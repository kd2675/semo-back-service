package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "duty_request")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class DutyRequest extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "duty_request_id")
    private Long dutyRequestId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "duty_shift_id", nullable = false)
    private Long dutyShiftId;

    @Column(name = "kind", nullable = false, length = 20)
    private String kind;

    @Column(name = "status_code", nullable = false, length = 30)
    private String statusCode;

    @Column(name = "from_assignment_id", nullable = true)
    private Long fromAssignmentId;

    @Column(name = "requester_club_profile_id", nullable = false)
    private Long requesterClubProfileId;

    @Column(name = "requester_name", nullable = false, length = 100)
    private String requesterName;

    @Column(name = "candidate_club_profile_id", nullable = true)
    private Long candidateClubProfileId;

    @Column(name = "candidate_name", nullable = false, length = 100)
    private String candidateName;

    @Column(name = "note", nullable = false, length = 1000)
    private String note;

    public void offer(Long profileId, String name) {
        this.candidateClubProfileId = profileId;
        this.candidateName = name;
        this.statusCode = "REVIEW_PENDING";
    }

    public void withdraw() {
        this.candidateClubProfileId = null;
        this.candidateName = "";
        this.statusCode = "OPEN";
    }

    public void close(String status) {
        this.statusCode = status;
    }
}
