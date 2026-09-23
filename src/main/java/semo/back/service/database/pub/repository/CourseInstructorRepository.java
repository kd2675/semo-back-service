package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.CourseInstructor;

public interface CourseInstructorRepository extends JpaRepository<CourseInstructor, Long> {
    java.util.List<CourseInstructor> findByCohortIdInAndEndedAtIsNull(
            java.util.Collection<Long> ids);

    List<CourseInstructor> findByCohortIdOrderByInstructorIdDesc(Long cohortId);

    @Query("select i from CourseInstructor i where i.cohortId = :cohortId and i.endedAt is null")
    Optional<CourseInstructor> findByCohortIdAndEndedAtIsNull(Long cohortId);

    Optional<CourseInstructor> findByInstructorIdAndCohortId(Long id, Long cohortId);

    @Query(
            "select (count(i) > 0) from CourseInstructor i where i.cohortId = :cohortId and i.clubProfileId=:profileId and i.endedAt is null")
    boolean existsByCohortIdAndClubProfileIdAndEndedAtIsNull(Long cohortId, Long profileId);

    boolean existsByClubIdAndClubProfileIdAndEndedAtIsNull(Long clubId, Long profileId);
}
