package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(
        name = "lost_found_claim",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_lost_found_claimant",
                        columnNames = {"item_id", "claimant_club_profile_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class LostFoundClaim extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "claim_id")
    private Long claimId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "claimant_club_profile_id", nullable = false)
    private Long claimantClubProfileId;

    @Column(name = "evidence", nullable = false, columnDefinition = "TEXT")
    private String evidence;

    @Column(name = "contact_hint", nullable = false, length = 200)
    private String contactHint;

    @Column(name = "status_code", nullable = false, length = 20)
    private String statusCode;

    @Column(name = "review_note", length = 1000)
    private String reviewNote;

    @Column(name = "reviewed_by_club_profile_id")
    private Long reviewedByClubProfileId;

    @Column(name = "reviewed_at")
    private java.time.LocalDateTime reviewedAt;

    public void review(String status, String note, Long actor) {
        statusCode = status;
        reviewNote = note;
        reviewedByClubProfileId = actor;
        reviewedAt = java.time.LocalDateTime.now();
    }

    public void cancel() {
        statusCode = "CANCELLED";
    }
}
