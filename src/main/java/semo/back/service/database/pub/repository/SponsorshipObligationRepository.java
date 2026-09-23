package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.SponsorshipObligation;
import semo.back.service.database.pub.entity.ClubProfile;

public interface SponsorshipObligationRepository
        extends JpaRepository<SponsorshipObligation, Long> {
    Optional<SponsorshipObligation> findBySponsorshipObligationIdAndSponsorshipAgreementIdAndClubId(
            Long id, Long agreementId, Long clubId);

    @Query(
            "select o from SponsorshipObligation o where o.sponsorshipAgreementId = :agreementId and (:profileId is null or o.assigneeProfileId = :profileId) order by o.sponsorshipObligationId desc")
    Page<SponsorshipObligation> findVisible(Long agreementId, Long profileId, Pageable pageable);

    @Query(
            "select o from SponsorshipObligation o where o.sponsorshipAgreementId = :agreementId and o.statusCode in ('OPEN','RETURNED','SUBMITTED') order by o.sponsorshipObligationId asc")
    List<SponsorshipObligation> findUnresolved(Long agreementId, Pageable pageable);

    @Query(
            "select count(o) from SponsorshipObligation o where o.sponsorshipAgreementId = :agreementId and o.statusCode <> 'CANCELLED'")
    long countNotCancelled(Long agreementId);

    @Query(
            "select distinct o.assigneeProfileId from SponsorshipObligation o where o.sponsorshipAgreementId = :agreementId and o.statusCode <> 'CANCELLED'")
    List<Long> findCurrentAssignees(Long agreementId);

    interface AgreementCounts {
        Long getAgreementId();

        long getTotalCount();

        long getVerifiedCount();

        long getUnfulfilledCount();

        long getInvalidCount();

        long getClubCount();

        long getPartnerCount();

        long getOpenCount();

        long getUnresolvedCount();

        long getOwnCount();
    }

    @Query(
            "select o.sponsorshipAgreementId as agreementId, sum(case when o.statusCode <> 'CANCELLED' then 1 else 0 end) as totalCount, sum(case when o.statusCode = 'VERIFIED' then 1 else 0 end) as verifiedCount, sum(case when o.statusCode = 'UNFULFILLED' then 1 else 0 end) as unfulfilledCount, sum(case when o.statusCode <> 'CANCELLED' and (o.dueOn < a.startsOn or o.dueOn > a.endsOn or m.clubMemberId is null or m.membershipStatus <> 'ACTIVE') then 1 else 0 end) as invalidCount, sum(case when o.statusCode <> 'CANCELLED' and o.partyCode = 'CLUB' then 1 else 0 end) as clubCount, sum(case when o.statusCode <> 'CANCELLED' and o.partyCode = 'PARTNER' then 1 else 0 end) as partnerCount, sum(case when o.statusCode = 'OPEN' then 1 else 0 end) as openCount, sum(case when o.statusCode in ('OPEN','RETURNED','SUBMITTED') then 1 else 0 end) as unresolvedCount, sum(case when o.assigneeProfileId = :profileId then 1 else 0 end) as ownCount from SponsorshipObligation o join SponsorshipAgreement a on a.sponsorshipAgreementId = o.sponsorshipAgreementId left join ClubProfile cp on cp.clubProfileId = o.assigneeProfileId left join ClubMember m on m.clubMemberId = cp.clubMemberId and m.clubId = o.clubId where o.sponsorshipAgreementId in :agreementIds group by o.sponsorshipAgreementId")
    List<AgreementCounts> countForAgreements(List<Long> agreementIds, Long profileId);

    @Query(
            "select cp.clubProfileId from ClubProfile cp join ClubMember m on m.clubMemberId = cp.clubMemberId where m.clubId = :clubId and cp.clubProfileId in :profileIds and m.membershipStatus = 'ACTIVE'")
    List<Long> findActiveProfiles(Long clubId, List<Long> profileIds);

    @Query(
            "select cp from ClubProfile cp join ClubMember m on m.clubMemberId = cp.clubMemberId where m.clubId = :clubId and m.membershipStatus = 'ACTIVE' and (:search = '' or locate(:search,lower(cp.displayName)) > 0) order by cp.clubProfileId asc")
    Page<ClubProfile> findAssignees(Long clubId, String search, Pageable pageable);

    @Query(
            "select count(o) from SponsorshipObligation o join SponsorshipAgreement a on a.sponsorshipAgreementId = o.sponsorshipAgreementId where o.clubId = :clubId and o.assigneeProfileId = :profileId and o.statusCode in ('OPEN','RETURNED') and a.statusCode = 'ACTIVE' and a.startsOn <= :today")
    long countAssignedPending(Long clubId, Long profileId, LocalDate today);

    @Query(
            "select count(o) from SponsorshipObligation o join SponsorshipAgreement a on a.sponsorshipAgreementId = o.sponsorshipAgreementId where o.clubId = :clubId and o.assigneeProfileId = :profileId and o.statusCode in ('OPEN','RETURNED') and a.statusCode = 'ACTIVE' and a.startsOn <= :today and o.dueOn < :today")
    long countAssignedOverdue(Long clubId, Long profileId, LocalDate today);

    @Query(
            "select count(o) from SponsorshipObligation o join SponsorshipAgreement a on a.sponsorshipAgreementId = o.sponsorshipAgreementId where o.clubId = :clubId and o.statusCode = 'SUBMITTED' and a.statusCode = 'ACTIVE'")
    long countReviewPending(Long clubId);

    @Query(
            "select count(o) from SponsorshipObligation o join SponsorshipAgreement a on a.sponsorshipAgreementId = o.sponsorshipAgreementId where o.clubId = :clubId and o.statusCode in ('OPEN','RETURNED') and a.statusCode = 'ACTIVE' and o.dueOn < :today")
    long countUnsubmittedOverdue(Long clubId, LocalDate today);

    @Query(
            "select count(o) from SponsorshipObligation o join SponsorshipAgreement a on a.sponsorshipAgreementId = o.sponsorshipAgreementId where o.clubId = :clubId and o.statusCode in ('OPEN','RETURNED','SUBMITTED') and a.statusCode = 'ACTIVE' and o.dueOn < :today")
    long countOverdue(Long clubId, LocalDate today);
}
