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

import semo.back.service.database.pub.entity.MaintenanceInspection;

public interface MaintenanceInspectionRepository
        extends JpaRepository<MaintenanceInspection, Long> {
    Page<MaintenanceInspection>
            findByClubIdAndMaintenanceFacilityIdOrderByMaintenanceInspectionIdDesc(
                    Long clubId, Long facilityId, Pageable pageable);
}
