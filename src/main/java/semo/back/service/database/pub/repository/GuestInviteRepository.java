package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.GuestInvite;

public interface GuestInviteRepository extends JpaRepository<GuestInvite, Long> {
    Optional<GuestInvite> findByTokenHash(String tokenHash);

    Optional<GuestInvite> findByInviteIdAndClubId(Long id, Long clubId);

    List<GuestInvite> findBySessionIdAndInviterProfileIdOrderByInviteIdDesc(
            Long sessionId, Long profileId, Pageable pageable);

    long
            countBySessionIdAndInviterProfileIdAndRevokedFalseAndClaimedProfileIdIsNullAndExpiresAtAfter(
                    Long sessionId, Long profileId, java.time.LocalDateTime now);
}
