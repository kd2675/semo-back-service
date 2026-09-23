package semo.back.service.feature.groupbuy.vo;

import java.util.List;

public record GroupBuyDetailResponse(
        Long clubId,
        String clubName,
        boolean canManage,
        GroupBuyCampaignResponse campaign,
        List<GroupBuyOptionResponse> options,
        GroupBuyOrderResponse myOrder,
        List<GroupBuyOrderResponse> orders,
        int ordersPage,
        boolean hasMoreOrders,
        long pendingOrderCount) {}
