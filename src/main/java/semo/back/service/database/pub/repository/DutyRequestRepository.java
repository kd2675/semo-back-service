package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.DutyRequest;

public interface DutyRequestRepository extends JpaRepository<DutyRequest, Long> {
    Optional<DutyRequest> findByDutyRequestIdAndDutyShiftIdAndClubId(
            Long id, Long shiftId, Long clubId);

    boolean existsByDutyShiftId(Long shiftId);

    @Query(
            "select count(r) from DutyRequest r where r.dutyShiftId = :shiftId and r.candidateClubProfileId = :profileId and r.statusCode in ('OPEN','REVIEW_PENDING')")
    long countCandidatePending(Long shiftId, Long profileId);

    @Query(
            "select count(r) from DutyRequest r where r.fromAssignmentId = :assignmentId and r.statusCode in ('OPEN','REVIEW_PENDING')")
    long countReplacementPending(Long assignmentId);

    @Query(
            "select r from DutyRequest r where r.dutyShiftId = :shiftId and r.statusCode in ('OPEN','REVIEW_PENDING') order by r.dutyRequestId asc")
    List<DutyRequest> findPending(Long shiftId, Pageable pageable);

    @Query(
            "select r from DutyRequest r where r.fromAssignmentId = :assignmentId and r.statusCode in ('OPEN','REVIEW_PENDING')")
    List<DutyRequest> findReplacementPending(Long assignmentId);

    @Query(
            "select r from DutyRequest r where r.dutyShiftId = :shiftId and (:profileId is null or r.requesterClubProfileId = :profileId or r.candidateClubProfileId = :profileId or (r.kind = 'REPLACEMENT' and r.statusCode = 'OPEN')) order by r.dutyRequestId desc")
    Page<DutyRequest> findVisible(Long shiftId, Long profileId, Pageable pageable);

    @Query(
            "select count(r) from DutyRequest r where r.dutyShiftId = :shiftId and r.kind = 'REPLACEMENT' and r.statusCode = 'OPEN'")
    long countOpenReplacements(Long shiftId);

    @Query(
            "select count(r) from DutyRequest r join DutyShift s on s.dutyShiftId = r.dutyShiftId where r.clubId = :clubId and (:candidateProfileId is null or r.candidateClubProfileId = :candidateProfileId) and r.statusCode = 'REVIEW_PENDING' and s.statusCode = 'OPEN' and s.startsAt > :now")
    long countReviewable(Long clubId, Long candidateProfileId, LocalDateTime now);

    interface ShiftCounts {
        Long getShiftId();

        long getHistoryCount();

        long getCandidatePendingCount();

        long getOpenReplacementCount();
    }

    @Query(
            "select r.dutyShiftId as shiftId, count(r) as historyCount, sum(case when r.candidateClubProfileId = :profileId and r.statusCode in ('OPEN','REVIEW_PENDING') then 1 else 0 end) as candidatePendingCount, sum(case when r.kind = 'REPLACEMENT' and r.statusCode = 'OPEN' then 1 else 0 end) as openReplacementCount from DutyRequest r where r.dutyShiftId in :shiftIds group by r.dutyShiftId")
    List<ShiftCounts> countForShifts(List<Long> shiftIds, Long profileId);

    @Query(
            "select r.fromAssignmentId from DutyRequest r where r.fromAssignmentId in :assignmentIds and r.statusCode in ('OPEN','REVIEW_PENDING')")
    List<Long> findAssignmentsWithPendingReplacement(List<Long> assignmentIds);
}
