package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ConsumableMovement;

public interface ConsumableMovementRepository extends JpaRepository<ConsumableMovement, Long> {
    // A current locking read also works with MySQL's default REPEATABLE_READ snapshots.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select movement from ConsumableMovement movement where movement.clubId = :clubId and movement.operationKey = :operationKey")
    Optional<ConsumableMovement> findOperationForUpdate(Long clubId, String operationKey);

    Page<ConsumableMovement> findByClubIdAndConsumableItemIdOrderByConsumableMovementIdDesc(
            Long clubId, Long itemId, Pageable pageable);

    boolean existsByConsumableItemId(Long itemId);

    long countByConsumableRequestId(Long requestId);

    @Query(
            "select coalesce(sum(movement.delta),0) from ConsumableMovement movement where movement.consumableItemId = :itemId")
    long sumDelta(Long itemId);
}
