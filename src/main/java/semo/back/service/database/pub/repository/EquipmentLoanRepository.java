package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.EquipmentLoan;

public interface EquipmentLoanRepository extends JpaRepository<EquipmentLoan, Long> {
    @Query(
            "select record.equipmentItemId from EquipmentLoan record where record.equipmentLoanId = :id and record.clubId = :clubId")
    Optional<Long> findResourceId(Long id, Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select loan from EquipmentLoan loan where loan.equipmentLoanId = :id and loan.clubId = :clubId")
    Optional<EquipmentLoan> findForUpdate(Long id, Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select loan from EquipmentLoan loan where loan.equipmentItemId = :itemId and loan.statusCode in ('APPROVED','BORROWED')")
    List<EquipmentLoan> findHeldForUpdate(Long itemId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select loan from EquipmentLoan loan where loan.equipmentItemId = :itemId and loan.requesterClubProfileId = :profileId and loan.statusCode in ('REQUESTED','APPROVED','BORROWED')")
    List<EquipmentLoan> findOwnActiveForUpdate(Long itemId, Long profileId);

    @Query(
            "select loan from EquipmentLoan loan where loan.clubId = :clubId and (:profileId is null or loan.requesterClubProfileId = :profileId) and (:activeOnly = false or loan.statusCode in ('REQUESTED','APPROVED','BORROWED')) order by loan.equipmentLoanId desc")
    Page<EquipmentLoan> findFeed(
            Long clubId, Long profileId, boolean activeOnly, Pageable pageable);

    boolean existsByEquipmentItemIdAndStatusCodeIn(Long itemId, Collection<String> statuses);

    boolean existsByEquipmentItemIdAndRequesterClubProfileIdAndStatusCodeIn(
            Long itemId, Long profileId, Collection<String> statuses);

    @Query(
            "select distinct loan.equipmentItemId from EquipmentLoan loan where loan.equipmentItemId in :itemIds and loan.statusCode in ('APPROVED','BORROWED')")
    List<Long> findUnavailableItemIds(Collection<Long> itemIds);

    @Query(
            "select distinct loan.equipmentItemId from EquipmentLoan loan where loan.equipmentItemId in :itemIds and loan.requesterClubProfileId = :profileId and loan.statusCode in ('REQUESTED','APPROVED','BORROWED')")
    List<Long> findOwnActiveItemIds(Collection<Long> itemIds, Long profileId);

    @Query(
            "select count(loan) from EquipmentLoan loan where loan.clubId = :clubId and loan.requesterClubProfileId = :profileId and (loan.statusCode = 'APPROVED' or (loan.statusCode = 'BORROWED' and loan.dueAt >= :now))")
    long countMemberActionable(Long clubId, Long profileId, LocalDateTime now);

    @Query(
            "select count(loan) from EquipmentLoan loan where loan.clubId = :clubId and loan.statusCode = 'APPROVED'")
    long countAwaitingPickup(Long clubId);

    @Query(
            "select count(loan) from EquipmentLoan loan where loan.clubId = :clubId and (:profileId is null or loan.requesterClubProfileId = :profileId) and loan.statusCode = 'REQUESTED'")
    long countPending(Long clubId, Long profileId);

    @Query(
            "select count(loan) from EquipmentLoan loan where loan.clubId = :clubId and (:profileId is null or loan.requesterClubProfileId = :profileId) and loan.statusCode = 'BORROWED' and loan.dueAt < :now")
    long countOverdue(Long clubId, Long profileId, LocalDateTime now);
}
