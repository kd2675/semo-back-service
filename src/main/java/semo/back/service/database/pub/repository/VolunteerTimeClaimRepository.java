package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.VolunteerTimeClaim;

public interface VolunteerTimeClaimRepository extends JpaRepository<VolunteerTimeClaim, Long> {
    Optional<VolunteerTimeClaim> findByVolunteerTimeClaimIdAndClubId(Long id, Long clubId);

    @Query(
            "select c from VolunteerTimeClaim c where c.clubId = :clubId and (:profileId is null or c.clubProfileId = :profileId) and (:status = 'ALL' or c.statusCode = :status) and (:search = '' or lower(c.activityTitle) like concat('%', :search, '%') or lower(c.description) like concat('%', :search, '%') or lower(c.memberName) like concat('%', :search, '%')) order by c.volunteerTimeClaimId desc")
    Page<VolunteerTimeClaim> findFeed(
            Long clubId, Long profileId, String status, String search, Pageable pageable);

    @Query(
            "select count(c) from VolunteerTimeClaim c where c.clubId = :clubId and c.clubProfileId = :profileId and c.statusCode in ('DRAFT','RETURNED')")
    long countOwnPending(Long clubId, Long profileId);

    @Query(
            "select count(c) from VolunteerTimeClaim c where c.clubId = :clubId and c.clubProfileId <> :reviewerProfileId and c.statusCode = 'SUBMITTED'")
    long countReviewPending(Long clubId, Long reviewerProfileId);

    @Query(
            "select count(c) from VolunteerTimeClaim c where c.clubId = :clubId and c.clubProfileId <> :reviewerProfileId and c.statusCode = 'SUBMITTED' and c.submittedAt <= :cutoff")
    long countReviewOverdue(Long clubId, Long reviewerProfileId, LocalDateTime cutoff);

    @Query(
            "select coalesce(sum(c.recordedMinutes), 0) from VolunteerTimeClaim c where c.clubId = :clubId and (:profileId is null or c.clubProfileId = :profileId) and c.statusCode = 'APPROVED'")
    long sumApprovedMinutes(Long clubId, Long profileId);

    @Query(
            "select count(c) from VolunteerTimeClaim c where c.clubId = :clubId and c.clubProfileId = :profileId and c.volunteerTimeClaimId <> :claimId and c.statusCode = 'APPROVED' and c.startsAt < :endsAt and c.endsAt > :startsAt")
    long countApprovedOverlaps(
            Long clubId,
            Long profileId,
            Long claimId,
            LocalDateTime startsAt,
            LocalDateTime endsAt);

    @Query(
            "select p.clubProfileId from ClubProfile p join ClubMember m on m.clubMemberId = p.clubMemberId where m.clubId = :clubId and m.membershipStatus = 'ACTIVE' and p.clubProfileId in :profileIds")
    List<Long> findActiveProfiles(Long clubId, List<Long> profileIds);
}
