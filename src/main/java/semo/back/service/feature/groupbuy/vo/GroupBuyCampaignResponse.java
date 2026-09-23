package semo.back.service.feature.groupbuy.vo;

import java.time.LocalDateTime;

public record GroupBuyCampaignResponse(
        Long campaignId,
        String title,
        String description,
        String paymentInstructions,
        String pickupInstructions,
        LocalDateTime closesAt,
        String statusCode,
        String cancelReason) {}
