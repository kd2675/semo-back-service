package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.SpaceReservation;

public interface SpaceReservationRepository extends JpaRepository<SpaceReservation, Long> {
    @Query(
            "select record.reservationSpaceId from SpaceReservation record where record.spaceReservationId = :id and record.clubId = :clubId")
    Optional<Long> findResourceId(Long id, Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select booking from SpaceReservation booking where booking.spaceReservationId = :id and booking.clubId = :clubId")
    Optional<SpaceReservation> findForUpdate(Long id, Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select booking from SpaceReservation booking where booking.reservationSpaceId = :spaceId and booking.statusCode = 'APPROVED' and booking.startAt < :endAt and booking.endAt > :startAt")
    List<SpaceReservation> findOverlappingForUpdate(
            Long spaceId, LocalDateTime startAt, LocalDateTime endAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select booking from SpaceReservation booking where booking.reservationSpaceId = :spaceId and booking.statusCode = 'APPROVED' and booking.endAt > :now")
    List<SpaceReservation> findFutureApprovedForUpdate(Long spaceId, LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select booking from SpaceReservation booking where booking.reservationSpaceId = :spaceId and booking.requesterClubProfileId = :profileId and booking.statusCode in ('REQUESTED','APPROVED') and booking.startAt < :endAt and booking.endAt > :startAt")
    List<SpaceReservation> findOwnOverlappingForUpdate(
            Long spaceId, Long profileId, LocalDateTime startAt, LocalDateTime endAt);

    @Query(
            "select booking from SpaceReservation booking where booking.clubId = :clubId and (:profileId is null or booking.requesterClubProfileId = :profileId) and (:activeOnly = false or booking.statusCode in ('REQUESTED','APPROVED')) order by booking.spaceReservationId desc")
    Page<SpaceReservation> findFeed(
            Long clubId, Long profileId, boolean activeOnly, Pageable pageable);

    @Query(
            "select count(booking) from SpaceReservation booking where booking.reservationSpaceId = :spaceId and booking.statusCode = 'APPROVED' and booking.startAt < :endAt and booking.endAt > :startAt")
    long countOverlapping(Long spaceId, LocalDateTime startAt, LocalDateTime endAt);

    @Query(
            "select count(booking) from SpaceReservation booking where booking.reservationSpaceId = :spaceId and booking.statusCode = 'APPROVED' and booking.endAt > :now")
    long countFutureApproved(Long spaceId, LocalDateTime now);

    @Query(
            "select booking from SpaceReservation booking where booking.clubId = :clubId and booking.statusCode = 'APPROVED' and booking.startAt < :endAt and booking.endAt > :startAt order by booking.startAt, booking.spaceReservationId")
    Page<SpaceReservation> findAvailability(
            Long clubId, LocalDateTime startAt, LocalDateTime endAt, Pageable pageable);

    @Query(
            "select count(booking) from SpaceReservation booking where booking.clubId = :clubId and booking.requesterClubProfileId = :profileId and booking.statusCode = 'APPROVED' and booking.endAt >= :now")
    long countMemberUpcoming(Long clubId, Long profileId, LocalDateTime now);

    @Query(
            "select count(booking) from SpaceReservation booking where booking.clubId = :clubId and (:profileId is null or booking.requesterClubProfileId = :profileId) and booking.statusCode = 'REQUESTED'")
    long countPending(Long clubId, Long profileId);

    @Query(
            "select count(booking) from SpaceReservation booking where booking.clubId = :clubId and (:profileId is null or booking.requesterClubProfileId = :profileId) and booking.statusCode = 'APPROVED' and booking.endAt < :now")
    long countAwaitingCompletion(Long clubId, Long profileId, LocalDateTime now);
}
