package semo.back.service.feature.groupbuy.vo;

import java.time.LocalDateTime;
import java.util.List;

public record GroupBuyCampaignRequest(
        String title,
        String description,
        String paymentInstructions,
        String pickupInstructions,
        LocalDateTime closesAt,
        List<GroupBuyOptionRequest> options) {}
