package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.MentoringEvent;

public interface MentoringEventRepository extends JpaRepository<MentoringEvent, Long> {
    @Query(
            "select e from MentoringEvent e where e.mentoringProgramId = :programId and (:profileId is null or e.actionCode in ('CREATE','UPDATE','CLOSE_PROGRAM') or e.enrollmentClubProfileId = :profileId or e.mentorClubProfileId = :profileId or e.menteeClubProfileId = :profileId) order by e.mentoringEventId desc")
    Page<MentoringEvent> findVisible(Long programId, Long profileId, Pageable pageable);

    long countByMentoringProgramId(Long programId);
}
