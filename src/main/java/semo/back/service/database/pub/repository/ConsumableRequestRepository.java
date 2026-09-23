package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ConsumableRequest;

public interface ConsumableRequestRepository extends JpaRepository<ConsumableRequest, Long> {
    @Query(
            "select request.consumableItemId from ConsumableRequest request where request.consumableRequestId = :id and request.clubId = :clubId")
    Optional<Long> findItemId(Long id, Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select request from ConsumableRequest request where request.consumableRequestId = :id and request.clubId = :clubId")
    Optional<ConsumableRequest> findForUpdate(Long id, Long clubId);

    @Query(
            "select request from ConsumableRequest request where request.consumableRequestId = :id and request.clubId = :clubId and (:profileId is null or request.requesterClubProfileId = :profileId)")
    Optional<ConsumableRequest> findVisible(Long id, Long clubId, Long profileId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select request from ConsumableRequest request where request.consumableItemId = :itemId and request.statusCode = 'REQUESTED' and (:profileId is null or request.requesterClubProfileId = :profileId)")
    List<ConsumableRequest> findPendingForUpdate(Long itemId, Long profileId);

    @Query(
            "select request from ConsumableRequest request left join ClubProfile profile on profile.clubProfileId = request.requesterClubProfileId where request.clubId = :clubId and (:profileId is null or request.requesterClubProfileId = :profileId) and (:status = 'ALL' or request.statusCode = :status) and (:search = '' or locate(:search,lower(request.itemName)) > 0 or locate(:search,lower(request.purpose)) > 0 or locate(:search,lower(profile.displayName)) > 0) order by request.consumableRequestId desc")
    Page<ConsumableRequest> findFeed(
            Long clubId, Long profileId, String status, String search, Pageable pageable);

    @Query(
            "select count(request) from ConsumableRequest request where request.clubId = :clubId and (:profileId is null or request.requesterClubProfileId = :profileId) and request.statusCode = 'REQUESTED'")
    long countPending(Long clubId, Long profileId);

    boolean existsByConsumableItemId(Long itemId);
}
