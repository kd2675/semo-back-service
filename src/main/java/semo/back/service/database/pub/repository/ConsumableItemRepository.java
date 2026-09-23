package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ConsumableItem;

public interface ConsumableItemRepository extends JpaRepository<ConsumableItem, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select item from ConsumableItem item where item.consumableItemId = :id and item.clubId = :clubId")
    Optional<ConsumableItem> findForUpdate(Long id, Long clubId);

    Optional<ConsumableItem> findByConsumableItemIdAndClubId(Long id, Long clubId);

    @Query(
            "select item from ConsumableItem item where item.clubId = :clubId and (:includeInactive = true or item.active = true) and (:lowStockOnly = false or (item.active = true and item.quantity <= item.lowStockThreshold)) and (:search = '' or locate(:search,lower(item.name)) > 0 or locate(:search,lower(item.description)) > 0) order by item.consumableItemId desc")
    Page<ConsumableItem> findCatalog(
            Long clubId,
            boolean includeInactive,
            boolean lowStockOnly,
            String search,
            Pageable pageable);

    @Query(
            "select count(item) from ConsumableItem item where item.clubId = :clubId and item.active = true and item.quantity <= item.lowStockThreshold")
    long countLowStock(Long clubId);
}
