package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.SponsorshipAgreement;

public interface SponsorshipAgreementRepository extends JpaRepository<SponsorshipAgreement, Long> {
    Optional<SponsorshipAgreement> findBySponsorshipAgreementIdAndClubId(Long id, Long clubId);

    @Query(
            "select a from SponsorshipAgreement a where a.clubId = :clubId and (:allVisible = true or a.statusCode in ('ACTIVE','CLOSED','TERMINATED')) and (:status = 'ALL' or a.statusCode = :status) and (:search = '' or locate(:search,lower(a.partnerName)) > 0 or locate(:search,lower(a.title)) > 0 or locate(:search,lower(a.publicSummary)) > 0) and (:myOnly = false or exists (select o.sponsorshipObligationId from SponsorshipObligation o where o.sponsorshipAgreementId = a.sponsorshipAgreementId and o.assigneeProfileId = :profileId)) order by a.sponsorshipAgreementId desc")
    Page<SponsorshipAgreement> findFeed(
            Long clubId,
            Long profileId,
            boolean allVisible,
            String status,
            String search,
            boolean myOnly,
            Pageable pageable);

    @Query(
            "select count(a) from SponsorshipAgreement a where a.clubId = :clubId and a.sponsorshipAgreementId <> :exceptId and a.statusCode = 'ACTIVE' and a.scopeCode = :scope and a.startsOn <= :endsOn and a.endsOn >= :startsOn and (a.exclusive = true or :exclusive = true)")
    long countConflicts(
            Long clubId,
            Long exceptId,
            String scope,
            LocalDate startsOn,
            LocalDate endsOn,
            boolean exclusive);

    @Query(
            "select count(a) from SponsorshipAgreement a where a.clubId = :clubId and a.statusCode = 'ACTIVE' and a.endsOn < :today and not exists (select o.sponsorshipObligationId from SponsorshipObligation o where o.sponsorshipAgreementId = a.sponsorshipAgreementId and o.statusCode in ('OPEN','RETURNED','SUBMITTED'))")
    long countReadyToClose(Long clubId, LocalDate today);
}
