package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.DutyShift;

public interface DutyShiftRepository extends JpaRepository<DutyShift, Long> {
    Optional<DutyShift> findByDutyShiftIdAndClubId(Long id, Long clubId);

    @Query(
            "select shift from DutyShift shift where shift.clubId = :clubId and (:status = 'ALL' or shift.statusCode = :status) and (:search = '' or locate(:search,lower(shift.title)) > 0 or locate(:search,lower(shift.location)) > 0 or locate(:search,lower(shift.instructions)) > 0) and (:myOnly = false or exists (select a.dutyAssignmentId from DutyAssignment a where a.dutyShiftId = shift.dutyShiftId and a.clubProfileId = :profileId) or exists (select r.dutyRequestId from DutyRequest r where r.dutyShiftId = shift.dutyShiftId and (r.requesterClubProfileId = :profileId or r.candidateClubProfileId = :profileId)) or exists (select e.dutyEventId from DutyEvent e where e.dutyShiftId = shift.dutyShiftId and (e.requesterClubProfileId = :profileId or e.candidateClubProfileId = :profileId))) order by case when :status = 'OPEN' then shift.startsAt else null end asc, shift.dutyShiftId desc")
    Page<DutyShift> findFeed(
            Long clubId,
            Long profileId,
            String status,
            String search,
            boolean myOnly,
            Pageable pageable);

    @Query(
            "select count(shift) from DutyShift shift where shift.clubId = :clubId and shift.statusCode = 'OPEN' and (shift.endsAt <= :now or (select count(a) from DutyAssignment a where a.dutyShiftId = shift.dutyShiftId and a.statusCode = 'ACTIVE') < shift.capacity)")
    long countNeedsAttention(Long clubId, LocalDateTime now);

    @Query(
            "select count(shift) from DutyShift shift where shift.clubId = :clubId and shift.statusCode = 'OPEN' and shift.endsAt <= :now")
    long countOverdue(Long clubId, LocalDateTime now);

    @Query(
            "select count(shift) from DutyShift shift where shift.clubId = :clubId and shift.statusCode = 'OPEN' and shift.startsAt > :now and (select count(a) from DutyAssignment a where a.dutyShiftId = shift.dutyShiftId and a.statusCode = 'ACTIVE') < shift.capacity")
    long countFutureVacancies(Long clubId, LocalDateTime now);
}
