package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.QualificationEvent;

public interface QualificationEventRepository extends JpaRepository<QualificationEvent, Long> {
    Optional<QualificationEvent> findByQualificationEventIdAndClubId(Long id, Long clubId);

    Optional<QualificationEvent> findByQualificationEventIdAndQualificationClaimIdAndClubId(
            Long id, Long claimId, Long clubId);

    Page<QualificationEvent> findByQualificationClaimIdOrderByQualificationEventIdDesc(
            Long claimId, Pageable page);

    long countByQualificationClaimId(Long claimId);

    @Query(
            "select e from QualificationEvent e where e.qualificationClaimId in :claimIds and e.qualificationEventId=(select max(n.qualificationEventId) from QualificationEvent n where n.qualificationClaimId=e.qualificationClaimId and n.actionCode=e.actionCode)")
    List<QualificationEvent> findLatestSources(List<Long> claimIds);
}
