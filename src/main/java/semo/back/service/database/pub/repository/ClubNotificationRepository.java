package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ClubNotification;

public interface ClubNotificationRepository extends JpaRepository<ClubNotification, Long> {
    @Query(
            "select coalesce(max(n.clubNotificationId), 0) from ClubNotification n where n.profileId = :profileId")
    long latestId(Long profileId);

    @Query(
            "select n from ClubNotification n where n.profileId = :profileId and n.clubNotificationId > :afterId and not exists(select r.profilePushReceiptId from ProfilePushReceipt r where r.subscriptionId = :subscriptionId and r.notificationId = n.clubNotificationId) order by n.clubNotificationId")
    List<ClubNotification> pendingPush(
            Long profileId, Long afterId, Long subscriptionId, Pageable pageable);

    boolean existsByEventKey(String eventKey);

    Optional<ClubNotification> findByClubNotificationIdAndProfileId(
            Long clubNotificationId, Long profileId);

    long countByProfileIdAndReadAtIsNull(Long profileId);

    @Query(
            """
            select notification
            from ClubNotification notification
            where notification.profileId = :profileId
              and (:unreadOnly = false or notification.readAt is null)
              and (:beforeId is null or notification.clubNotificationId < :beforeId)
            order by notification.clubNotificationId desc
            """)
    List<ClubNotification> findFeed(
            Long profileId, boolean unreadOnly, Long beforeId, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            update ClubNotification notification
            set notification.readAt = :readAt
              , notification.updateDate = :readAt
            where notification.profileId = :profileId
              and notification.readAt is null
            """)
    int markAllRead(Long profileId, java.time.LocalDateTime readAt);
}
