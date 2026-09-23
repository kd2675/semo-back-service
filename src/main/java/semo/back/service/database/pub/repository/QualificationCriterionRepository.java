package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.QualificationCriterion;

public interface QualificationCriterionRepository
        extends JpaRepository<QualificationCriterion, Long> {
    Optional<QualificationCriterion> findByQualificationCriterionIdAndQualificationTypeIdAndClubId(
            Long id, Long typeId, Long clubId);

    Optional<QualificationCriterion> findByQualificationTypeIdAndRevisionNumber(
            Long typeId, int revision);

    Page<QualificationCriterion> findByQualificationTypeIdOrderByRevisionNumberDesc(
            Long typeId, Pageable page);

    @Query(
            "select r from QualificationCriterion r join QualificationType t on t.qualificationTypeId=r.qualificationTypeId where t.qualificationTypeId in :typeIds and r.revisionNumber=t.currentRevisionNumber")
    List<QualificationCriterion> findCurrentForTypes(List<Long> typeIds);
}
