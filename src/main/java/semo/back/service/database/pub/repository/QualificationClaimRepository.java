package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.QualificationClaim;

public interface QualificationClaimRepository extends JpaRepository<QualificationClaim, Long> {
    String HEAD =
            "exists (select e.qualificationEventId from QualificationEvent e where e.qualificationClaimId=c.qualificationClaimId and e.actionCode='APPROVE' and not exists (select n.qualificationEventId from QualificationEvent n where n.clubId=c.clubId and n.qualificationTypeId=c.qualificationTypeId and n.claimantClubProfileId=c.claimantClubProfileId and n.actionCode='APPROVE' and n.qualificationEventId>e.qualificationEventId))";
    String NO_ONGOING =
            "not exists (select o.qualificationClaimId from QualificationClaim o where o.clubId=c.clubId and o.qualificationTypeId=c.qualificationTypeId and o.claimantClubProfileId=c.claimantClubProfileId and o.statusCode in ('DRAFT','SUBMITTED','RETURNED'))";
    String PAIR =
            "exists (select r.qualificationClaimId from QualificationClaim r where r.qualificationClaimId in :referenceIds and r.clubId=c.clubId and r.qualificationTypeId=c.qualificationTypeId and r.claimantClubProfileId=c.claimantClubProfileId)";

    Optional<QualificationClaim> findByQualificationClaimIdAndClubId(Long id, Long clubId);

    @Query(
            "select c from QualificationClaim c where c.clubId=:clubId and c.qualificationTypeId=:typeId and c.claimantClubProfileId=:profileId and c.statusCode in ('DRAFT','SUBMITTED','RETURNED')")
    Optional<QualificationClaim> findOngoing(Long clubId, Long typeId, Long profileId);

    @Query(
            "select c from QualificationClaim c where c.clubId=:clubId and c.qualificationTypeId=:typeId and c.claimantClubProfileId=:profileId and "
                    + HEAD)
    Optional<QualificationClaim> findHead(Long clubId, Long typeId, Long profileId);

    @Query("select c from QualificationClaim c where " + PAIR + " and " + HEAD)
    List<QualificationClaim> findHeadsForRows(List<Long> referenceIds);

    @Query(
            "select c from QualificationClaim c where "
                    + PAIR
                    + " and c.statusCode in ('DRAFT','SUBMITTED','RETURNED')")
    List<QualificationClaim> findOngoingForRows(List<Long> referenceIds);

    @Query(
            "select c from QualificationClaim c join QualificationType t on t.qualificationTypeId=c.qualificationTypeId where c.clubId=:clubId and (:profileId is null or c.claimantClubProfileId=:profileId) and (:status='ALL' or c.statusCode=:status) and (:search='' or lower(t.title) like concat('%',:search,'%') or lower(c.memberName) like concat('%',:search,'%')) order by case when :status='SUBMITTED' then c.submittedAt else null end asc, case when :status='SUBMITTED' then c.qualificationClaimId else null end asc,c.qualificationClaimId desc")
    Page<QualificationClaim> findFeed(
            Long clubId, Long profileId, String status, String search, Pageable page);

    @Query(
            "select c from QualificationClaim c join QualificationType t on t.qualificationTypeId=c.qualificationTypeId where c.clubId=:clubId and (:profileId is null or c.claimantClubProfileId=:profileId) and c.statusCode='APPROVED' and "
                    + HEAD
                    + " and (:effect='ALL' or (:effect='VALID' and (c.validUntil is null or c.validUntil>=:today)) or (:effect='EXPIRING' and c.validUntil>=:today and c.validUntil<=:horizon) or (:effect='EXPIRED' and c.validUntil<:today)) and (:search='' or lower(t.title) like concat('%',:search,'%') or lower(c.memberName) like concat('%',:search,'%')) order by case when c.validUntil is null then 1 else 0 end asc,c.validUntil asc,c.qualificationClaimId asc")
    Page<QualificationClaim> findRecognitionFeed(
            Long clubId,
            Long profileId,
            String effect,
            String search,
            LocalDate today,
            LocalDate horizon,
            Pageable page);

    @Query(
            "select p.clubProfileId from ClubProfile p join ClubMember m on m.clubMemberId=p.clubMemberId where m.clubId=:clubId and m.membershipStatus='ACTIVE' and p.clubProfileId in :profileIds")
    List<Long> findActiveProfiles(Long clubId, List<Long> profileIds);

    @Query(
            "select count(c) from QualificationClaim c where c.clubId=:clubId and c.claimantClubProfileId=:profileId and c.statusCode in ('DRAFT','RETURNED')")
    long countOwnDrafts(Long clubId, Long profileId);

    @Query(
            "select count(c) from QualificationClaim c join QualificationType t on t.qualificationTypeId=c.qualificationTypeId where c.clubId=:clubId and c.claimantClubProfileId=:profileId and c.statusCode='APPROVED' and c.validUntil<=:inclusiveEnd and t.acceptingApplications=true and "
                    + HEAD
                    + " and "
                    + NO_ONGOING)
    long countRenewableHeads(Long clubId, Long profileId, LocalDate inclusiveEnd);

    default long countOwnPending(Long clubId, Long profileId, LocalDate today) {
        return countOwnDrafts(clubId, profileId)
                + countRenewableHeads(clubId, profileId, today.plusDays(30));
    }

    default long countOwnOverdue(Long clubId, Long profileId, LocalDate today) {
        return countRenewableHeads(clubId, profileId, today.minusDays(1));
    }

    @Query(
            "select count(c) from QualificationClaim c where c.clubId=:clubId and c.claimantClubProfileId<>:reviewerProfileId and c.statusCode='SUBMITTED'")
    long countReviewPending(Long clubId, Long reviewerProfileId);

    @Query(
            "select count(c) from QualificationClaim c where c.clubId=:clubId and c.claimantClubProfileId<>:reviewerProfileId and c.statusCode='SUBMITTED' and c.submittedAt<=:cutoff")
    long countReviewOverdue(Long clubId, Long reviewerProfileId, LocalDateTime cutoff);
}
