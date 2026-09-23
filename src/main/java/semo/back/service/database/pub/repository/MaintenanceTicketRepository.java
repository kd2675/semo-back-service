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

import semo.back.service.database.pub.entity.MaintenanceTicket;

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, Long> {
    @Query(
            "select ticket.maintenanceFacilityId from MaintenanceTicket ticket where ticket.maintenanceTicketId = :id and ticket.clubId = :clubId")
    Optional<Long> findFacilityId(Long id, Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select ticket from MaintenanceTicket ticket where ticket.maintenanceTicketId = :id and ticket.clubId = :clubId")
    Optional<MaintenanceTicket> findForUpdate(Long id, Long clubId);

    @Query(
            "select ticket from MaintenanceTicket ticket where ticket.maintenanceTicketId = :id and ticket.clubId = :clubId and (:profileId is null or ticket.reporterClubProfileId = :profileId or ticket.assigneeClubProfileId = :profileId)")
    Optional<MaintenanceTicket> findVisible(Long id, Long clubId, Long profileId);

    @Query(
            "select ticket from MaintenanceTicket ticket where ticket.clubId = :clubId and (:profileId is null or ticket.reporterClubProfileId = :profileId or ticket.assigneeClubProfileId = :profileId) and (:status = 'ALL' or (:status = 'OPEN' and ticket.statusCode in ('RECEIVED','IN_PROGRESS','AWAITING_VERIFICATION')) or ticket.statusCode = :status) and (:search = '' or locate(:search,lower(ticket.facilityName)) > 0 or locate(:search,lower(ticket.title)) > 0 or locate(:search,lower(ticket.description)) > 0) order by ticket.maintenanceTicketId desc")
    Page<MaintenanceTicket> findFeed(
            Long clubId, Long profileId, String status, String search, Pageable pageable);

    @Query(
            "select count(ticket) from MaintenanceTicket ticket where ticket.clubId = :clubId and (:profileId is null or ticket.reporterClubProfileId = :profileId or ticket.assigneeClubProfileId = :profileId) and ticket.statusCode in ('RECEIVED','IN_PROGRESS','AWAITING_VERIFICATION')")
    long countOpenScoped(Long clubId, Long profileId);

    @Query(
            "select count(ticket) from MaintenanceTicket ticket where ticket.maintenanceFacilityId = :facilityId and ticket.statusCode in ('RECEIVED','IN_PROGRESS','AWAITING_VERIFICATION')")
    long countOpenByFacility(Long facilityId);

    interface FacilityCount {
        Long getFacilityId();

        long getOpenCount();
    }

    @Query(
            "select ticket.maintenanceFacilityId as facilityId, count(ticket) as openCount from MaintenanceTicket ticket where ticket.maintenanceFacilityId in :facilityIds and ticket.statusCode in ('RECEIVED','IN_PROGRESS','AWAITING_VERIFICATION') group by ticket.maintenanceFacilityId")
    List<FacilityCount> countOpenByFacilities(List<Long> facilityIds);
}
