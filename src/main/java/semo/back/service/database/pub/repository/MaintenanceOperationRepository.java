package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.MaintenanceOperation;

public interface MaintenanceOperationRepository extends JpaRepository<MaintenanceOperation, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select operation from MaintenanceOperation operation where operation.clubId = :clubId and operation.operationKey = :key")
    Optional<MaintenanceOperation> findForUpdate(Long clubId, String key);
}
