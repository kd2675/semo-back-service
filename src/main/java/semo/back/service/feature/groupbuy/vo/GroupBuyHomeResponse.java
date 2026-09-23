package semo.back.service.feature.groupbuy.vo;

import java.util.List;

public record GroupBuyHomeResponse(
        Long clubId,
        String clubName,
        boolean canManage,
        List<GroupBuyCampaignResponse> campaigns,
        int page,
        boolean hasMore) {}
