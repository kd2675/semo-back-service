package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.LockerAllocation;

public interface LockerAllocationRepository extends JpaRepository<LockerAllocation, Long> {
    Optional<LockerAllocation> findByLockerAllocationIdAndClubId(Long id, Long clubId);

    @Query(
            "select a from LockerAllocation a where a.clubId = :clubId and a.claimantClubProfileId = :profileId and a.statusCode in ('WAITING','OFFERED','ASSIGNED','RENEWAL_PENDING','RETURN_PENDING')")
    Optional<LockerAllocation> findCurrentOwn(Long clubId, Long profileId);

    @Query(
            "select count(a) from LockerAllocation a where a.clubId = :clubId and a.claimantClubProfileId = :profileId and a.lockerAllocationId <> :allocationId and a.statusCode in ('WAITING','OFFERED','ASSIGNED','RENEWAL_PENDING','RETURN_PENDING')")
    long countOtherCurrent(Long clubId, Long profileId, Long allocationId);

    Optional<LockerAllocation>
            findFirstByClubIdAndStatusCodeOrderByQueuedAtAscLockerAllocationIdAsc(
                    Long clubId, String statusCode);

    long countByClubIdAndStatusCode(Long clubId, String statusCode);

    @Query(
            "select a from LockerAllocation a where a.clubId = :clubId and (:profileId is null or a.claimantClubProfileId = :profileId) and (:status = 'ALL' or a.statusCode = :status) and (:search = '' or lower(a.requestNote) like concat('%', :search, '%') or lower(a.memberName) like concat('%', :search, '%') or lower(a.resourceLabel) like concat('%', :search, '%')) order by case when :status = 'WAITING' then a.queuedAt else null end asc, case when :status = 'WAITING' then a.lockerAllocationId else null end asc, a.lockerAllocationId desc")
    Page<LockerAllocation> findFeed(
            Long clubId, Long profileId, String status, String search, Pageable pageable);

    @Query(
            "select count(a) from LockerAllocation a where a.clubId = :clubId and a.lockerResourceId = :resourceId and a.statusCode in ('OFFERED','ASSIGNED','RENEWAL_PENDING','RETURN_PENDING')")
    long countHolding(Long clubId, Long resourceId);

    @Query(
            "select a from LockerAllocation a where a.clubId = :clubId and a.lockerResourceId in :resourceIds and a.statusCode in ('OFFERED','ASSIGNED','RENEWAL_PENDING','RETURN_PENDING')")
    List<LockerAllocation> findHolders(Long clubId, List<Long> resourceIds);

    interface QueuePosition {
        Long getAllocationId();

        long getQueuePosition();
    }

    @Query(
            "select a.lockerAllocationId as allocationId, count(w) + 1 as queuePosition from LockerAllocation a left join LockerAllocation w on w.clubId = a.clubId and w.statusCode = 'WAITING' and (w.queuedAt < a.queuedAt or (w.queuedAt = a.queuedAt and w.lockerAllocationId < a.lockerAllocationId)) where a.lockerAllocationId in :allocationIds and a.statusCode = 'WAITING' group by a.lockerAllocationId")
    List<QueuePosition> findQueuePositions(List<Long> allocationIds);

    @Query(
            "select p.clubProfileId from ClubProfile p join ClubMember m on m.clubMemberId = p.clubMemberId where m.clubId = :clubId and m.membershipStatus = 'ACTIVE' and p.clubProfileId in :profileIds")
    List<Long> findActiveProfiles(Long clubId, List<Long> profileIds);

    @Query(
            "select count(a) from LockerAllocation a where a.clubId = :clubId and a.claimantClubProfileId = :profileId and ((a.statusCode = 'OFFERED' and a.offerDueAt >= :now) or (a.statusCode = 'ASSIGNED' and a.endsOn < :today))")
    long countOwnPending(Long clubId, Long profileId, LocalDateTime now, LocalDate today);

    @Query(
            "select count(a) from LockerAllocation a where a.clubId = :clubId and a.claimantClubProfileId = :profileId and a.statusCode = 'ASSIGNED' and a.endsOn < :today")
    long countOwnOverdue(Long clubId, Long profileId, LocalDate today);

    @Query(
            "select count(a) from LockerAllocation a where a.clubId = :clubId and (a.statusCode in ('WAITING','RENEWAL_PENDING','RETURN_PENDING') or (a.statusCode = 'OFFERED' and a.offerDueAt < :now) or (a.statusCode = 'ASSIGNED' and a.endsOn < :today))")
    long countAdminPending(Long clubId, LocalDateTime now, LocalDate today);

    @Query(
            "select count(a) from LockerAllocation a where a.clubId = :clubId and ((a.statusCode = 'OFFERED' and a.offerDueAt < :now) or (a.statusCode in ('ASSIGNED','RENEWAL_PENDING','RETURN_PENDING') and a.endsOn < :today))")
    long countAdminOverdue(Long clubId, LocalDateTime now, LocalDate today);
}
