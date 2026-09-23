package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.DutyAssignment;

public interface DutyAssignmentRepository extends JpaRepository<DutyAssignment, Long> {
    Optional<DutyAssignment> findByDutyAssignmentIdAndDutyShiftIdAndClubId(
            Long id, Long shiftId, Long clubId);

    List<DutyAssignment> findByDutyShiftIdAndStatusCodeOrderByDutyAssignmentIdAsc(
            Long shiftId, String statusCode);

    Optional<DutyAssignment> findByDutyShiftIdAndClubProfileIdAndStatusCode(
            Long shiftId, Long profileId, String statusCode);

    long countByDutyShiftIdAndStatusCode(Long shiftId, String statusCode);

    boolean existsByDutyShiftId(Long shiftId);

    @Query(
            "select count(a) from DutyAssignment a join DutyShift s on s.dutyShiftId = a.dutyShiftId where a.clubId = :clubId and a.clubProfileId = :profileId and a.statusCode = 'ACTIVE' and s.statusCode = 'OPEN' and s.endsAt > :now")
    long countUpcomingAssigned(Long clubId, Long profileId, LocalDateTime now);

    @Query(
            "select count(a) from DutyAssignment a join DutyShift s on s.dutyShiftId = a.dutyShiftId where a.clubId = :clubId and a.clubProfileId = :profileId and a.statusCode = 'ACTIVE' and s.statusCode = 'OPEN' and s.dutyShiftId <> :shiftId and s.startsAt < :endsAt and s.endsAt > :startsAt")
    long countOverlaps(
            Long clubId,
            Long profileId,
            Long shiftId,
            LocalDateTime startsAt,
            LocalDateTime endsAt);

    interface ShiftCounts {
        Long getShiftId();

        long getActiveCount();

        long getHistoryCount();

        Long getOwnAssignmentId();
    }

    @Query(
            "select a.dutyShiftId as shiftId, sum(case when a.statusCode = 'ACTIVE' then 1 else 0 end) as activeCount, count(a) as historyCount, max(case when a.statusCode = 'ACTIVE' and a.clubProfileId = :profileId then a.dutyAssignmentId else 0 end) as ownAssignmentId from DutyAssignment a where a.dutyShiftId in :shiftIds group by a.dutyShiftId")
    List<ShiftCounts> countForShifts(List<Long> shiftIds, Long profileId);
}
