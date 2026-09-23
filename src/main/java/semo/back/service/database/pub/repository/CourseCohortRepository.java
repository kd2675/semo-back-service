package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.CourseCohort;

public interface CourseCohortRepository extends JpaRepository<CourseCohort, Long> {
    Optional<CourseCohort> findByCohortIdAndClubId(Long id, Long clubId);

    @Query(
            """
        select c from CourseCohort c where c.clubId = :clubId
        and (:admin = true or c.statusCode in ('PUBLISHED','OPEN','ACTIVE') or :scope = 'TEACHING')
        and (:status = 'ALL' or c.statusCode = :status or (:status = 'PUBLISHED' and c.statusCode in ('OPEN','ACTIVE')) or (:status = 'HIDDEN' and c.statusCode in ('COMPLETED','CANCELLED')))
        and (:scope = 'ALL' or (:scope = 'TEACHING' and exists (select i.instructorId from CourseInstructor i where i.cohortId = c.cohortId and i.clubProfileId = :profileId and i.endedAt is null)))
        and (:search = '' or lower(c.title) like :search escape '!' or lower(c.description) like :search escape '!'
          or exists (select i.instructorId from CourseInstructor i where i.cohortId = c.cohortId and i.endedAt is null and lower(i.displayName) like :search escape '!'))
        order by c.cohortId desc
        """)
    Slice<CourseCohort> search(
            Long clubId,
            boolean admin,
            String scope,
            Long profileId,
            String status,
            String search,
            Pageable page);
}
