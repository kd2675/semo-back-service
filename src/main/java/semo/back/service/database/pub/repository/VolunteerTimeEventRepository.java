package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.VolunteerTimeEvent;

public interface VolunteerTimeEventRepository extends JpaRepository<VolunteerTimeEvent, Long> {
    Optional<VolunteerTimeEvent> findByVolunteerTimeEventIdAndVolunteerTimeClaimIdAndClubId(
            Long id, Long claimId, Long clubId);

    Page<VolunteerTimeEvent> findByVolunteerTimeClaimIdOrderByVolunteerTimeEventIdDesc(
            Long claimId, Pageable pageable);

    long countByVolunteerTimeClaimId(Long claimId);

    @Query(
            "select max(e.volunteerTimeEventId) from VolunteerTimeEvent e where e.volunteerTimeClaimId = :claimId and e.actionCode = :action")
    Long findLatestSource(Long claimId, String action);

    @Query(
            "select e from VolunteerTimeEvent e where e.volunteerTimeClaimId in :claimIds and e.actionCode in ('SUBMIT','APPROVE','RETURN','REVOKE') and e.volunteerTimeEventId = (select max(x.volunteerTimeEventId) from VolunteerTimeEvent x where x.volunteerTimeClaimId = e.volunteerTimeClaimId and x.actionCode = e.actionCode)")
    List<VolunteerTimeEvent> findLatestSources(List<Long> claimIds);

    @Query(
            "select coalesce(sum(e.creditDeltaMinutes), 0) from VolunteerTimeEvent e where e.clubId = :clubId and (:profileId is null or e.clubProfileId = :profileId)")
    long sumCreditDelta(Long clubId, Long profileId);
}
