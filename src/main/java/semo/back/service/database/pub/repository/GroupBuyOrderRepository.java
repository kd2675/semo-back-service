package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.GroupBuyOrder;

public interface GroupBuyOrderRepository extends JpaRepository<GroupBuyOrder, Long> {
    Optional<GroupBuyOrder> findByCampaignIdAndClubProfileId(Long campaignId, Long clubProfileId);

    Optional<GroupBuyOrder> findByOrderIdAndCampaignId(Long orderId, Long campaignId);

    List<GroupBuyOrder> findByCampaignIdOrderByOrderIdDesc(Long campaignId, Pageable pageable);

    List<GroupBuyOrder> findByCampaignIdAndStatusCodeOrderByOrderIdAsc(
            Long campaignId, String statusCode, Pageable pageable);

    long countByCampaignIdAndStatusCode(Long campaignId, String statusCode);

    @Query(
            "select coalesce(sum(o.quantity), 0) from GroupBuyOrder o where o.campaignId = :campaignId and o.optionId = :optionId and o.statusCode <> 'CANCELLED'")
    long sumOrderedQuantity(Long campaignId, Long optionId);

    @Query(
            "select o.optionId as optionId, sum(o.quantity) as quantity from GroupBuyOrder o where o.campaignId = :campaignId and o.statusCode <> 'CANCELLED' group by o.optionId")
    List<OptionQuantity> sumQuantities(Long campaignId);

    @Query(
            "select count(o) from GroupBuyOrder o, GroupBuyCampaign c where c.campaignId = o.campaignId and c.clubId = :clubId and o.clubProfileId = :clubProfileId and o.statusCode = 'APPLIED' and c.statusCode in ('CLOSED', 'DISTRIBUTING')")
    long countUserPending(Long clubId, Long clubProfileId);

    @Query(
            "select count(o) from GroupBuyOrder o, GroupBuyCampaign c where c.campaignId = o.campaignId and c.clubId = :clubId and o.statusCode = 'APPLIED' and c.statusCode in ('CLOSED', 'DISTRIBUTING')")
    long countAdminPending(Long clubId);

    interface OptionQuantity {
        Long getOptionId();

        Long getQuantity();
    }
}
