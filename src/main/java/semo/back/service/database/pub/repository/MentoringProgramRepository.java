package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.MentoringProgram;

public interface MentoringProgramRepository extends JpaRepository<MentoringProgram, Long> {
    Optional<MentoringProgram> findByMentoringProgramIdAndClubId(Long id, Long clubId);

    @Query(
            "select p from MentoringProgram p where p.clubId = :clubId and (:status = 'ALL' or p.statusCode = :status) and (:search = '' or locate(:search,lower(p.title)) > 0 or locate(:search,lower(p.description)) > 0) and (:myOnly = false or exists (select e.mentoringEnrollmentId from MentoringEnrollment e where e.mentoringProgramId = p.mentoringProgramId and e.clubProfileId = :profileId)) order by p.mentoringProgramId desc")
    Page<MentoringProgram> findFeed(
            Long clubId,
            Long profileId,
            String status,
            String search,
            boolean myOnly,
            Pageable pageable);
}
