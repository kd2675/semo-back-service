package semo.back.service.database.pub.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.GroupBuyOption;

public interface GroupBuyOptionRepository extends JpaRepository<GroupBuyOption, Long> {
    List<GroupBuyOption> findByCampaignIdOrderBySortOrderAscOptionIdAsc(Long campaignId);

    void deleteByCampaignId(Long campaignId);
}
