package semo.back.service.database.pub.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.ProfilePushReceipt;

public interface ProfilePushReceiptRepository extends JpaRepository<ProfilePushReceipt, Long> {
    void deleteBySubscriptionId(Long subscriptionId);
}
