package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.LockerEvent;

public interface LockerEventRepository extends JpaRepository<LockerEvent, Long> {
    Optional<LockerEvent> findByLockerEventIdAndLockerAllocationIdAndClubId(
            Long id, Long allocationId, Long clubId);

    Page<LockerEvent> findByLockerAllocationIdOrderByLockerEventIdDesc(
            Long allocationId, Pageable pageable);

    Page<LockerEvent> findByLockerResourceIdOrderByLockerEventIdDesc(
            Long resourceId, Pageable pageable);

    long countByLockerAllocationId(Long allocationId);

    @Query(
            "select e from LockerEvent e where e.lockerAllocationId in :allocationIds and e.lockerEventId = (select max(x.lockerEventId) from LockerEvent x where x.lockerAllocationId = e.lockerAllocationId and x.actionCode = e.actionCode)")
    List<LockerEvent> findLatestSources(List<Long> allocationIds);
}
