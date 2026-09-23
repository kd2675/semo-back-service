package semo.back.service.database.pub.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.EquipmentItem;

public interface EquipmentItemRepository extends JpaRepository<EquipmentItem, Long> {
    @Query(
            "select item from EquipmentItem item where item.clubId = :clubId and (:includeInactive = true or item.active = true) order by item.equipmentItemId desc")
    Page<EquipmentItem> findCatalog(Long clubId, boolean includeInactive, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select item from EquipmentItem item where item.equipmentItemId = :id and item.clubId = :clubId")
    Optional<EquipmentItem> findForUpdate(Long id, Long clubId);
}
