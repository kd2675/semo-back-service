package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import semo.back.service.database.pub.entity.LostFoundClaim;

public interface LostFoundClaimRepository extends JpaRepository<LostFoundClaim, Long> {
    long countByItemId(Long itemId);

    Slice<LostFoundClaim> findByClubIdAndStatusCodeInOrderByClaimIdAsc(
            Long clubId, List<String> statusCodes, Pageable pageable);

    long countByClubIdAndStatusCodeIn(Long clubId, List<String> statusCodes);

    List<LostFoundClaim> findByItemIdInAndClaimantClubProfileId(
            List<Long> itemIds, Long claimantClubProfileId);

    Optional<LostFoundClaim> findByItemIdAndClaimantClubProfileId(
            Long itemId, Long claimantClubProfileId);

    Optional<LostFoundClaim> findByClaimIdAndItemIdAndClubId(
            Long claimId, Long itemId, Long clubId);

    Slice<LostFoundClaim> findByItemIdAndClubIdOrderByClaimIdDesc(
            Long itemId, Long clubId, Pageable pageable);

    Slice<LostFoundClaim> findByClubIdAndClaimantClubProfileIdOrderByClaimIdDesc(
            Long clubId, Long claimantClubProfileId, Pageable pageable);

    List<LostFoundClaim> findByItemIdAndStatusCode(Long itemId, String statusCode);

    long countByClubIdAndStatusCode(Long clubId, String statusCode);

    long countByClubIdAndClaimantClubProfileIdAndStatusCode(
            Long clubId, Long claimantClubProfileId, String statusCode);
}
