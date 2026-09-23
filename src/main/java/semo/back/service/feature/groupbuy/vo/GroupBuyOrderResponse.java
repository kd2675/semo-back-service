package semo.back.service.feature.groupbuy.vo;

import java.time.LocalDateTime;

public record GroupBuyOrderResponse(
        Long orderId,
        Long clubProfileId,
        String displayName,
        Long optionId,
        String optionName,
        String unitPrice,
        int quantity,
        String totalAmount,
        String statusCode,
        LocalDateTime distributedAt,
        String closureReason) {}
