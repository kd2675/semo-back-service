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

import semo.back.service.database.pub.entity.MaintenanceFacility;

public interface MaintenanceFacilityRepository extends JpaRepository<MaintenanceFacility, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select facility from MaintenanceFacility facility where facility.maintenanceFacilityId = :id and facility.clubId = :clubId")
    Optional<MaintenanceFacility> findForUpdate(Long id, Long clubId);

    Optional<MaintenanceFacility> findByMaintenanceFacilityIdAndClubId(Long id, Long clubId);

    @Query(
            "select facility from MaintenanceFacility facility where facility.clubId = :clubId and (:includeInactive = true or facility.active = true) and (:dueOnly = false or (facility.active = true and facility.nextInspectionDueDate <= :today)) and (:search = '' or locate(:search,lower(facility.name)) > 0 or locate(:search,lower(facility.location)) > 0 or locate(:search,lower(facility.checklist)) > 0) order by facility.maintenanceFacilityId desc")
    Page<MaintenanceFacility> findCatalog(
            Long clubId,
            boolean includeInactive,
            boolean dueOnly,
            LocalDate today,
            String search,
            Pageable pageable);

    @Query(
            "select count(facility) from MaintenanceFacility facility where facility.clubId = :clubId and facility.active = true and facility.nextInspectionDueDate <= :inclusiveDate")
    long countDue(Long clubId, LocalDate inclusiveDate);
}
