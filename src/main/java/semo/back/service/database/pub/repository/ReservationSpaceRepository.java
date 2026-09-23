package semo.back.service.database.pub.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ReservationSpace;

public interface ReservationSpaceRepository extends JpaRepository<ReservationSpace, Long> {
    @Query(
            "select item from ReservationSpace item where item.clubId = :clubId and (:includeInactive = true or item.active = true) order by item.reservationSpaceId desc")
    Page<ReservationSpace> findCatalog(Long clubId, boolean includeInactive, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select item from ReservationSpace item where item.reservationSpaceId = :id and item.clubId = :clubId")
    Optional<ReservationSpace> findForUpdate(Long id, Long clubId);
}
