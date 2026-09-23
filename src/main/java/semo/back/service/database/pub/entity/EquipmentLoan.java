package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "equipment_loan")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class EquipmentLoan extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "equipment_loan_id")
    private Long equipmentLoanId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "equipment_item_id", nullable = false)
    private Long equipmentItemId;

    @Column(name = "requester_club_profile_id", nullable = false)
    private Long requesterClubProfileId;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "due_at", nullable = false)
    private LocalDateTime dueAt;

    @Column(name = "purpose", nullable = false, length = 500)
    private String purpose;

    @Column(name = "review_note", length = 500)
    private String reviewNote;

    @Column(name = "processed_by_club_profile_id")
    private Long processedByClubProfileId;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    public void transition(String status, String note, Long actorId) {
        this.statusCode = status;
        this.reviewNote = note;
        this.processedByClubProfileId = actorId;
        this.processedAt = LocalDateTime.now();
    }
}
