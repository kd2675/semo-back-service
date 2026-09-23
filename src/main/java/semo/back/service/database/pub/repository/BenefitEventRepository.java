package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.BenefitEvent;

public interface BenefitEventRepository extends JpaRepository<BenefitEvent, Long> {
    Optional<BenefitEvent> findByBenefitEventIdAndBenefitIssuanceIdAndMembershipBenefitIdAndClubId(
            Long id, Long issuanceId, Long benefitId, Long clubId);

    @Query(
            "select e from BenefitEvent e where e.membershipBenefitId = :benefitId and (:profileId is null or e.actionCode in ('CREATE','UPDATE','PAUSE_ISSUANCE','RESUME_ISSUANCE','CLOSE_BENEFIT','EXPIRE_ISSUANCES') or e.beneficiaryClubProfileId = :profileId) order by e.benefitEventId desc")
    Page<BenefitEvent> findVisible(Long benefitId, Long profileId, Pageable pageable);

    long countByMembershipBenefitId(Long benefitId);

    @Query(
            "select max(e.benefitEventId) from BenefitEvent e where e.benefitIssuanceId = :issuanceId and e.actionCode = 'REDEEM'")
    Long findLatestRedemption(Long issuanceId);

    interface Redemption {
        Long getIssuanceId();

        Long getEventId();
    }

    @Query(
            "select e.benefitIssuanceId as issuanceId, max(e.benefitEventId) as eventId from BenefitEvent e where e.benefitIssuanceId in :issuanceIds and e.actionCode = 'REDEEM' group by e.benefitIssuanceId")
    List<Redemption> findLatestRedemptions(List<Long> issuanceIds);
}
