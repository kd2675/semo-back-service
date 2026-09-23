package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ClubRuleAcknowledgement;

public interface ClubRuleAcknowledgementRepository
        extends JpaRepository<ClubRuleAcknowledgement, Long> {
    Optional<ClubRuleAcknowledgement> findByRuleVersionIdAndClubProfileId(
            Long versionId, Long profileId);

    List<ClubRuleAcknowledgement> findByRuleVersionIdInAndClubProfileId(
            Collection<Long> ids, Long profileId);

    Slice<ClubRuleAcknowledgement> findByRuleVersionIdAndClubIdOrderByAcknowledgedAtDesc(
            Long versionId, Long clubId, Pageable pageable);

    @Query(
            """
        select p.clubProfileId as profileId, p.displayName as displayName,
          a.acknowledgedAt as acknowledgedAt, a.memberName as acknowledgedName
        from ClubProfile p join ClubMember m on p.clubMemberId = m.clubMemberId
        left join ClubRuleAcknowledgement a on a.clubProfileId = p.clubProfileId and a.ruleVersionId = :versionId
        where m.clubId = :clubId and m.membershipStatus = 'ACTIVE'
          and (:pendingOnly = false or a.acknowledgementId is null)
        order by case when a.acknowledgementId is null then 0 else 1 end, p.clubProfileId
        """)
    Slice<MemberRow> members(Long clubId, Long versionId, boolean pendingOnly, Pageable pageable);

    @Query(
            """
        select count(a) from ClubRuleAcknowledgement a, ClubProfile p, ClubMember m
        where a.ruleVersionId = :versionId and a.clubProfileId = p.clubProfileId
          and p.clubMemberId = m.clubMemberId and m.clubId = :clubId and m.membershipStatus = 'ACTIVE'
        """)
    long countActive(Long clubId, Long versionId);

    @Query(
            "select count(m) from ClubMember m where m.clubId = :clubId and m.membershipStatus = 'ACTIVE'")
    long countMembers(Long clubId);

    interface MemberRow {
        Long getProfileId();

        String getDisplayName();

        java.time.LocalDateTime getAcknowledgedAt();

        String getAcknowledgedName();
    }
}
