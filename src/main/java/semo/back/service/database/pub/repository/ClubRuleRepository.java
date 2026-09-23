package semo.back.service.database.pub.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ClubRule;

public interface ClubRuleRepository extends JpaRepository<ClubRule, Long> {
    Optional<ClubRule> findByRuleIdAndClubId(Long ruleId, Long clubId);

    Optional<ClubRule> findByClubIdAndRequestKey(Long clubId, String requestKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ClubRule r where r.ruleId = :id and r.clubId = :clubId")
    Optional<ClubRule> lock(Long clubId, Long id);

    @Query(
            """
        select r from ClubRule r where r.clubId = :clubId
          and (:operator = true or r.lastVersion > 0)
          and (:status = 'ALL' or (:status = 'ACTIVE' and r.archivedAt is null)
               or (:status = 'ARCHIVED' and r.archivedAt is not null))
          and (:search = '' or (:operator = true and lower(r.draftTitle) like :search escape '!')
               or exists (select v.ruleVersionId from ClubRuleVersion v where v.ruleId = r.ruleId
                           and lower(v.title) like :search escape '!'))
        order by r.ruleId desc
        """)
    Slice<ClubRule> search(
            Long clubId, boolean operator, String status, String search, Pageable pageable);

    long countByClubIdAndArchivedAtIsNullAndDraftPendingTrue(Long clubId);
}
