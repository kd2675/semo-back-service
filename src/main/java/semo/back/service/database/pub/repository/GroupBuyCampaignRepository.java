package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.GroupBuyCampaign;

public interface GroupBuyCampaignRepository extends JpaRepository<GroupBuyCampaign, Long> {
    @Query(
            "select c from GroupBuyCampaign c where c.clubId = :clubId and (:admin = true or c.statusCode <> 'DRAFT') order by c.campaignId desc")
    List<GroupBuyCampaign> findPage(Long clubId, boolean admin, Pageable pageable);

    Optional<GroupBuyCampaign> findByCampaignIdAndClubId(Long campaignId, Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select c from GroupBuyCampaign c where c.campaignId = :campaignId and c.clubId = :clubId")
    Optional<GroupBuyCampaign> findForUpdate(Long campaignId, Long clubId);

    @Query(
            "select count(c) from GroupBuyCampaign c where c.clubId = :clubId and c.statusCode = 'OPEN' and c.closesAt <= :now")
    long countOverdue(Long clubId, LocalDateTime now);
}
