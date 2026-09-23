package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.CarpoolRequest;

public interface CarpoolRequestRepository extends JpaRepository<CarpoolRequest, Long> {
    Optional<CarpoolRequest> findByCarpoolRequestIdAndCarpoolRideIdAndClubId(
            Long id, Long rideId, Long clubId);

    boolean existsByCarpoolRideId(Long rideId);

    long countByCarpoolRideIdAndStatusCode(Long rideId, String status);

    boolean existsByCarpoolRideIdAndRiderClubProfileIdAndStatusCode(
            Long rideId, Long profileId, String status);

    @Query(
            "select count(r) from CarpoolRequest r where r.carpoolRideId = :rideId and r.riderClubProfileId = :profileId and r.statusCode in ('REQUESTED','APPROVED')")
    long countActiveRequest(Long rideId, Long profileId);

    @Query(
            "select r from CarpoolRequest r where r.carpoolRideId = :rideId and (:profileId is null or r.riderClubProfileId = :profileId) order by r.carpoolRequestId desc")
    Page<CarpoolRequest> findVisible(Long rideId, Long profileId, Pageable pageable);

    @Query(
            "select r from CarpoolRequest r where r.carpoolRideId = :rideId and r.statusCode in ('REQUESTED','APPROVED') order by r.carpoolRequestId asc")
    List<CarpoolRequest> findUnclosed(Long rideId, Pageable pageable);

    @Query(
            "select count(r) from CarpoolRequest r join CarpoolRide ride on ride.carpoolRideId = r.carpoolRideId where r.clubId = :clubId and r.riderClubProfileId = :profileId and ride.statusCode = 'OPEN' and ((r.statusCode = 'REQUESTED' and ride.departsAt > :now) or (r.statusCode = 'APPROVED' and ride.arrivesAt > :now))")
    long countOwnUpcoming(Long clubId, Long profileId, LocalDateTime now);

    @Query(
            "select count(r) from CarpoolRequest r join CarpoolRide ride on ride.carpoolRideId = r.carpoolRideId where r.clubId = :clubId and (:driverProfileId is null or ride.driverClubProfileId = :driverProfileId) and r.statusCode = 'REQUESTED' and ride.statusCode = 'OPEN' and ride.departsAt > :now")
    long countReviewable(Long clubId, Long driverProfileId, LocalDateTime now);

    interface RideCounts {
        Long getRideId();

        long getHistoryCount();

        long getApprovedCount();

        long getOwnHistoryCount();

        long getOwnActiveCount();

        long getOwnApprovedCount();
    }

    @Query(
            "select r.carpoolRideId as rideId, count(r) as historyCount, sum(case when r.statusCode = 'APPROVED' then 1 else 0 end) as approvedCount, sum(case when r.riderClubProfileId = :profileId then 1 else 0 end) as ownHistoryCount, sum(case when r.riderClubProfileId = :profileId and r.statusCode in ('REQUESTED','APPROVED') then 1 else 0 end) as ownActiveCount, sum(case when r.riderClubProfileId = :profileId and r.statusCode = 'APPROVED' then 1 else 0 end) as ownApprovedCount from CarpoolRequest r where r.carpoolRideId in :rideIds group by r.carpoolRideId")
    List<RideCounts> countForRides(List<Long> rideIds, Long profileId);
}
