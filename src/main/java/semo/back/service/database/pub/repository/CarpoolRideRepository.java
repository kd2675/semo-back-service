package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.CarpoolRide;

public interface CarpoolRideRepository extends JpaRepository<CarpoolRide, Long> {
    Optional<CarpoolRide> findByCarpoolRideIdAndClubId(Long id, Long clubId);

    @Query(
            "select r.carpoolRideId from CarpoolRide r join ClubProfile p on p.clubProfileId = r.driverClubProfileId join ClubMember m on m.clubMemberId = p.clubMemberId where r.carpoolRideId in :rideIds and m.clubId = r.clubId and m.membershipStatus = 'ACTIVE'")
    List<Long> findActiveDriverRideIds(List<Long> rideIds);

    @Query(
            "select ride from CarpoolRide ride where ride.clubId = :clubId and (:status = 'ALL' or ride.statusCode = :status) and (:search = '' or locate(:search,lower(ride.title)) > 0 or locate(:search,lower(ride.originArea)) > 0 or locate(:search,lower(ride.destinationArea)) > 0 or locate(:search,lower(ride.instructions)) > 0) and (:myOnly = false or ride.driverClubProfileId = :profileId or exists (select r.carpoolRequestId from CarpoolRequest r where r.carpoolRideId = ride.carpoolRideId and r.riderClubProfileId = :profileId)) order by case when :status = 'OPEN' then ride.departsAt else null end asc, ride.carpoolRideId desc")
    Page<CarpoolRide> findFeed(
            Long clubId,
            Long profileId,
            String status,
            String search,
            boolean myOnly,
            Pageable pageable);

    @Query(
            "select count(ride) from CarpoolRide ride where ride.clubId = :clubId and ride.driverClubProfileId = :profileId and ride.statusCode = 'OPEN' and ride.arrivesAt > :now")
    long countOwnUpcoming(Long clubId, Long profileId, LocalDateTime now);

    @Query(
            "select count(ride) from CarpoolRide ride where ride.clubId = :clubId and (:driverProfileId is null or ride.driverClubProfileId = :driverProfileId) and ride.statusCode = 'OPEN' and ride.arrivesAt <= :now")
    long countOverdue(Long clubId, Long driverProfileId, LocalDateTime now);

    @Query(
            "select count(ride) from CarpoolRide ride where ride.clubId = :clubId and (:excludeId is null or ride.carpoolRideId <> :excludeId) and ride.statusCode = 'OPEN' and ride.departsAt < :arrival and ride.arrivesAt > :departure and (ride.driverClubProfileId = :profileId or exists (select r.carpoolRequestId from CarpoolRequest r where r.carpoolRideId = ride.carpoolRideId and r.riderClubProfileId = :profileId and r.statusCode = 'APPROVED'))")
    long countCommitmentOverlaps(
            Long clubId,
            Long profileId,
            Long excludeId,
            LocalDateTime departure,
            LocalDateTime arrival);
}
