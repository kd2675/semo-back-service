package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.MembershipBenefit;

public interface MembershipBenefitRepository extends JpaRepository<MembershipBenefit, Long> {
    Optional<MembershipBenefit> findByMembershipBenefitIdAndClubId(Long id, Long clubId);

    @Query(
            "select b from MembershipBenefit b where b.clubId = :clubId and (:status = 'ALL' or b.statusCode = :status) and (:search = '' or locate(:search,lower(b.title)) > 0 or locate(:search,lower(b.description)) > 0 or locate(:search,lower(b.redemptionInstructions)) > 0) and (:myOnly = false or exists (select i.benefitIssuanceId from BenefitIssuance i where i.membershipBenefitId = b.membershipBenefitId and i.clubProfileId = :profileId)) order by b.membershipBenefitId desc")
    Page<MembershipBenefit> findFeed(
            Long clubId,
            Long profileId,
            String status,
            String search,
            boolean myOnly,
            Pageable pageable);
}
