package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ProfilePushSubscription;

public interface ProfilePushSubscriptionRepository
        extends JpaRepository<ProfilePushSubscription, Long> {
    Optional<ProfilePushSubscription> findByEndpointHash(String hash);

    long countByProfileId(Long profileId);

    @Query(
            "select s.profilePushSubscriptionId from ProfilePushSubscription s where s.nextAttemptAt <= :now order by s.nextAttemptAt, s.profilePushSubscriptionId")
    List<Long> due(LocalDateTime now, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ProfilePushSubscription s where s.profilePushSubscriptionId = :id")
    Optional<ProfilePushSubscription> lock(Long id);
}
