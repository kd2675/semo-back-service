package semo.back.service.database.pub.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import semo.back.service.common.jpa.CommonDateEntity;

@Entity
@Table(name = "lost_found_item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class LostFoundItem extends CommonDateEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "item_id")
    private Long itemId;

    @Column(name = "club_id", nullable = false)
    private Long clubId;

    @Column(name = "found_by_club_profile_id", nullable = false)
    private Long foundByClubProfileId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "found_place", nullable = false, length = 200)
    private String foundPlace;

    @Column(name = "found_date", nullable = false)
    private java.time.LocalDate foundDate;

    @Column(name = "status_code", nullable = false, length = 30)
    private String statusCode;

    @Column(name = "approved_claimant_club_profile_id")
    private Long approvedClaimantClubProfileId;

    @Column(name = "closure_reason", length = 1000)
    private String closureReason;

    @Column(name = "handled_by_club_profile_id")
    private Long handledByClubProfileId;

    @Column(name = "handed_over_at")
    private java.time.LocalDateTime handedOverAt;

    @Version
    @Column(name = "revision", nullable = false)
    private Long revision;

    public void approve(Long claimant, Long actor) {
        statusCode = "CLAIM_APPROVED";
        approvedClaimantClubProfileId = claimant;
        handledByClubProfileId = actor;
    }

    public void releaseApproval() {
        statusCode = "OPEN";
        approvedClaimantClubProfileId = null;
    }

    public void handOver(Long actor) {
        statusCode = "HANDED_OVER";
        handledByClubProfileId = actor;
        handedOverAt = java.time.LocalDateTime.now();
    }

    public void archive(String reason, Long actor) {
        statusCode = "ARCHIVED";
        closureReason = reason;
        handledByClubProfileId = actor;
    }
}
