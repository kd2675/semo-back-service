package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.MentoringEnrollment;

public interface MentoringEnrollmentRepository extends JpaRepository<MentoringEnrollment, Long> {
    Optional<MentoringEnrollment> findByMentoringEnrollmentIdAndMentoringProgramIdAndClubId(
            Long id, Long programId, Long clubId);

    boolean existsByMentoringProgramId(Long programId);

    boolean existsByMentoringProgramIdAndClubProfileIdAndStatusCode(
            Long programId, Long profileId, String status);

    @Query(
            "select e from MentoringEnrollment e where e.mentoringProgramId = :programId and (:profileId is null or e.clubProfileId = :profileId) order by e.mentoringEnrollmentId desc")
    Page<MentoringEnrollment> findVisible(Long programId, Long profileId, Pageable pageable);

    @Query(
            "select e from MentoringEnrollment e where e.mentoringProgramId = :programId and e.statusCode = 'ENROLLED' order by e.mentoringEnrollmentId asc")
    List<MentoringEnrollment> findEnrolled(Long programId, Pageable pageable);

    @Query(
            "select e from MentoringEnrollment e join ClubProfile cp on cp.clubProfileId = e.clubProfileId join ClubMember member on member.clubMemberId = cp.clubMemberId where e.mentoringProgramId = :programId and e.statusCode = 'ENROLLED' and e.roleCode = :role and member.clubId = e.clubId and member.membershipStatus = 'ACTIVE' and (select count(m) from MentoringMatch m where m.statusCode in ('PROPOSED','ACTIVE') and (m.mentorEnrollmentId = e.mentoringEnrollmentId or m.menteeEnrollmentId = e.mentoringEnrollmentId)) < :capacity order by e.mentoringEnrollmentId asc")
    Page<MentoringEnrollment> findCandidates(
            Long programId, String role, int capacity, Pageable pageable);

    @Query(
            "select count(e) from MentoringEnrollment e join MentoringProgram p on p.mentoringProgramId = e.mentoringProgramId join ClubProfile cp on cp.clubProfileId = e.clubProfileId join ClubMember member on member.clubMemberId = cp.clubMemberId where e.clubId = :clubId and (:profileId is null or e.clubProfileId = :profileId) and e.statusCode = 'ENROLLED' and p.statusCode = 'OPEN' and member.clubId = e.clubId and member.membershipStatus = 'ACTIVE' and not exists (select m.mentoringMatchId from MentoringMatch m where m.statusCode in ('PROPOSED','ACTIVE') and (m.mentorEnrollmentId = e.mentoringEnrollmentId or m.menteeEnrollmentId = e.mentoringEnrollmentId))")
    long countWaiting(Long clubId, Long profileId);

    interface ProgramCounts {
        Long getProgramId();

        long getHistoryCount();

        long getOwnHistoryCount();

        long getOwnEnrolledCount();
    }

    @Query(
            "select e.mentoringProgramId as programId, count(e) as historyCount, sum(case when e.clubProfileId = :profileId then 1 else 0 end) as ownHistoryCount, sum(case when e.clubProfileId = :profileId and e.statusCode = 'ENROLLED' then 1 else 0 end) as ownEnrolledCount from MentoringEnrollment e where e.mentoringProgramId in :programIds group by e.mentoringProgramId")
    List<ProgramCounts> countForPrograms(List<Long> programIds, Long profileId);

    @Query(
            "select cp.clubProfileId from ClubProfile cp join ClubMember member on member.clubMemberId = cp.clubMemberId where member.clubId = :clubId and cp.clubProfileId in :profileIds and member.membershipStatus = 'ACTIVE'")
    List<Long> findActiveProfiles(Long clubId, List<Long> profileIds);
}
