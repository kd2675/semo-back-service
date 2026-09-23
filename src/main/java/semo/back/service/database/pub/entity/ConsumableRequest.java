package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "consumable_request")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ConsumableRequest extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "consumable_request_id")
    private Long consumableRequestId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "consumable_item_id", nullable = false)
    private Long consumableItemId;

    @Column(name = "requester_club_profile_id", nullable = false)
    private Long requesterClubProfileId;

    @Column(name = "item_name", nullable = false, length = 120)
    private String itemName;

    @Column(name = "unit", nullable = false, length = 20)
    private String unit;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "purpose", nullable = false, length = 500)
    private String purpose;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "review_note", nullable = false, length = 500)
    private String reviewNote;

    @Column(name = "processed_by_club_profile_id")
    private Long processedByClubProfileId;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    public void complete(String statusCode, String note, Long actorId) {
        this.statusCode = statusCode;
        this.reviewNote = note;
        this.processedByClubProfileId = actorId;
        this.processedAt = LocalDateTime.now();
    }
}
