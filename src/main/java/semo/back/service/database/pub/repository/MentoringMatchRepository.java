package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.MentoringMatch;

public interface MentoringMatchRepository extends JpaRepository<MentoringMatch, Long> {
    Optional<MentoringMatch> findByMentoringMatchIdAndMentoringProgramIdAndClubId(
            Long id, Long programId, Long clubId);

    @Query(
            "select m from MentoringMatch m where m.mentoringProgramId = :programId and (:profileId is null or m.mentorClubProfileId = :profileId or m.menteeClubProfileId = :profileId) order by m.mentoringMatchId desc")
    Page<MentoringMatch> findVisible(Long programId, Long profileId, Pageable pageable);

    @Query(
            "select count(m) from MentoringMatch m where m.mentoringProgramId = :programId and m.statusCode in ('PROPOSED','ACTIVE') and (:exceptId is null or m.mentoringMatchId <> :exceptId)")
    long countLiveProgram(Long programId, Long exceptId);

    @Query(
            "select count(m) from MentoringMatch m where (m.mentorEnrollmentId = :enrollmentId or m.menteeEnrollmentId = :enrollmentId) and m.statusCode in ('PROPOSED','ACTIVE') and (:exceptId is null or m.mentoringMatchId <> :exceptId)")
    long countLiveEnrollment(Long enrollmentId, Long exceptId);

    interface ProgramCounts {
        Long getProgramId();

        long getLiveCount();
    }

    @Query(
            "select m.mentoringProgramId as programId, count(m) as liveCount from MentoringMatch m where m.mentoringProgramId in :programIds and m.statusCode in ('PROPOSED','ACTIVE') group by m.mentoringProgramId")
    List<ProgramCounts> countForPrograms(List<Long> programIds);

    interface EnrollmentCounts {
        Long getEnrollmentId();

        long getLiveCount();
    }

    @Query(
            "select m.mentorEnrollmentId as enrollmentId, count(m) as liveCount from MentoringMatch m where m.mentorEnrollmentId in :ids and m.statusCode in ('PROPOSED','ACTIVE') group by m.mentorEnrollmentId")
    List<EnrollmentCounts> countForMentors(List<Long> ids);

    @Query(
            "select m.menteeEnrollmentId as enrollmentId, count(m) as liveCount from MentoringMatch m where m.menteeEnrollmentId in :ids and m.statusCode in ('PROPOSED','ACTIVE') group by m.menteeEnrollmentId")
    List<EnrollmentCounts> countForMentees(List<Long> ids);

    @Query(
            "select count(m) from MentoringMatch m join MentoringProgram p on p.mentoringProgramId = m.mentoringProgramId where m.clubId = :clubId and p.statusCode = 'OPEN' and m.statusCode = 'PROPOSED' and m.responseDueDate >= :today and ((m.mentorClubProfileId = :profileId and m.mentorAccepted = false) or (m.menteeClubProfileId = :profileId and m.menteeAccepted = false))")
    long countPendingResponse(Long clubId, Long profileId, LocalDate today);

    @Query(
            "select count(m) from MentoringMatch m where m.clubId = :clubId and m.statusCode = 'ACTIVE' and (:profileId is null or m.mentorClubProfileId = :profileId or m.menteeClubProfileId = :profileId)")
    long countActive(Long clubId, Long profileId);

    @Query(
            "select count(m) from MentoringMatch m join MentoringProgram p on p.mentoringProgramId = m.mentoringProgramId where m.clubId = :clubId and p.statusCode = 'OPEN' and m.statusCode = 'PROPOSED' and m.responseDueDate < :today")
    long countOverdue(Long clubId, LocalDate today);
}
