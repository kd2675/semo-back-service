package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "duty_assignment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class DutyAssignment extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "duty_assignment_id")
    private Long dutyAssignmentId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "duty_shift_id", nullable = false)
    private Long dutyShiftId;

    @Column(name = "club_profile_id", nullable = false)
    private Long clubProfileId;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    public void close(String status) {
        this.statusCode = status;
    }
}
