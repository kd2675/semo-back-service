package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.QualificationType;

public interface QualificationTypeRepository extends JpaRepository<QualificationType, Long> {
    Optional<QualificationType> findByQualificationTypeIdAndClubId(Long id, Long clubId);

    @Query(
            "select count(t) from QualificationType t where t.clubId=:clubId and (:excludedId is null or t.qualificationTypeId<>:excludedId) and lower(t.title)=lower(:title)")
    long countTitleConflict(Long clubId, Long excludedId, String title);

    @Query(
            "select t from QualificationType t where t.clubId=:clubId and (:status='ALL' or (:status='ACTIVE' and t.acceptingApplications=true) or (:status='PAUSED' and t.acceptingApplications=false)) and (:search='' or lower(t.title) like concat('%',:search,'%')) order by t.title asc,t.qualificationTypeId asc")
    Page<QualificationType> findFeed(Long clubId, String status, String search, Pageable page);
}
