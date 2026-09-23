package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.*;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ClubRuleVersion;

public interface ClubRuleVersionRepository extends JpaRepository<ClubRuleVersion, Long> {
    Optional<ClubRuleVersion> findByRuleIdAndClubIdAndVersionNumber(
            Long ruleId, Long clubId, int versionNumber);

    Slice<ClubRuleVersion> findByRuleIdAndClubIdOrderByVersionNumberDesc(
            Long ruleId, Long clubId, Pageable pageable);

    @Query(
            """
        select v from ClubRuleVersion v where v.ruleId in :ids and (
          not exists (select n.ruleVersionId from ClubRuleVersion n where n.ruleId = v.ruleId and n.versionNumber > v.versionNumber)
          or (v.cancelledAt is null and (v.effectiveDate > :today or not exists (
            select n.ruleVersionId from ClubRuleVersion n where n.ruleId = v.ruleId and n.cancelledAt is null
              and n.effectiveDate <= :today and n.versionNumber > v.versionNumber))))
        order by v.versionNumber desc
        """)
    List<ClubRuleVersion> highlights(Collection<Long> ids, LocalDate today);

    @Query(
            """
        select count(v) from ClubRuleVersion v, ClubRule r
        where v.ruleId = r.ruleId and r.clubId = :clubId and r.archivedAt is null
          and v.cancelledAt is null and v.effectiveDate <= :today and v.acknowledgementRequired = true
          and not exists (select newer.ruleVersionId from ClubRuleVersion newer
            where newer.ruleId = r.ruleId and newer.cancelledAt is null and newer.effectiveDate <= :today
              and newer.versionNumber > v.versionNumber)
          and not exists (select a.acknowledgementId from ClubRuleAcknowledgement a
            where a.ruleVersionId = v.ruleVersionId and a.clubProfileId = :profileId)
        """)
    long countPending(Long clubId, Long profileId, LocalDate today);
}
