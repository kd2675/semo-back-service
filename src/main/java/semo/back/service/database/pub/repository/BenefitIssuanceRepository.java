package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.BenefitIssuance;

public interface BenefitIssuanceRepository extends JpaRepository<BenefitIssuance, Long> {
    Optional<BenefitIssuance> findByBenefitIssuanceIdAndMembershipBenefitIdAndClubId(
            Long id, Long benefitId, Long clubId);

    boolean existsByMembershipBenefitId(Long benefitId);

    long countByMembershipBenefitIdAndStatusCode(Long benefitId, String status);

    @Query(
            "select count(i) from BenefitIssuance i where i.membershipBenefitId = :benefitId and (:profileId is null or i.clubProfileId = :profileId) and i.statusCode in ('ISSUED','REDEEMED','EXPIRED')")
    long countCommitted(Long benefitId, Long profileId);

    @Query(
            "select i from BenefitIssuance i where i.membershipBenefitId = :benefitId and (:profileId is null or i.clubProfileId = :profileId) order by i.benefitIssuanceId desc")
    Page<BenefitIssuance> findVisible(Long benefitId, Long profileId, Pageable pageable);

    @Query(
            "select i from BenefitIssuance i where i.membershipBenefitId = :benefitId and i.statusCode = 'ISSUED' order by i.benefitIssuanceId asc")
    List<BenefitIssuance> findIssued(Long benefitId, Pageable pageable);

    @Query(
            "select count(i) from BenefitIssuance i join MembershipBenefit b on b.membershipBenefitId = i.membershipBenefitId where i.clubId = :clubId and i.statusCode = 'ISSUED' and b.statusCode in ('ACTIVE','PAUSED') and (:profileId is null or (i.clubProfileId = :profileId and b.startsOn <= :today and b.endsOn >= :today))")
    long countPending(Long clubId, Long profileId, LocalDate today);

    @Query(
            "select count(i) from BenefitIssuance i join MembershipBenefit b on b.membershipBenefitId = i.membershipBenefitId where i.clubId = :clubId and i.statusCode = 'ISSUED' and b.statusCode in ('ACTIVE','PAUSED') and b.endsOn < :today")
    long countOverdue(Long clubId, LocalDate today);

    interface BenefitCounts {
        Long getBenefitId();

        long getCommittedCount();

        long getIssuedCount();

        long getRedeemedCount();

        long getExpiredCount();

        long getOwnCommittedCount();

        long getHistoryCount();

        long getOwnHistoryCount();
    }

    @Query(
            "select i.membershipBenefitId as benefitId, sum(case when i.statusCode <> 'CANCELLED' then 1 else 0 end) as committedCount, sum(case when i.statusCode = 'ISSUED' then 1 else 0 end) as issuedCount, sum(case when i.statusCode = 'REDEEMED' then 1 else 0 end) as redeemedCount, sum(case when i.statusCode = 'EXPIRED' then 1 else 0 end) as expiredCount, sum(case when i.clubProfileId = :profileId and i.statusCode <> 'CANCELLED' then 1 else 0 end) as ownCommittedCount, count(i) as historyCount, sum(case when i.clubProfileId = :profileId then 1 else 0 end) as ownHistoryCount from BenefitIssuance i where i.membershipBenefitId in :benefitIds group by i.membershipBenefitId")
    List<BenefitCounts> countForBenefits(List<Long> benefitIds, Long profileId);

    @Query(
            "select cp.clubProfileId from ClubProfile cp join ClubMember member on member.clubMemberId = cp.clubMemberId where member.clubId = :clubId and cp.clubProfileId in :profileIds and member.membershipStatus = 'ACTIVE'")
    List<Long> findActiveProfiles(Long clubId, List<Long> profileIds);
}
