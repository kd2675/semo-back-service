package semo.back.service.feature.groupbuy.vo;

public record GroupBuyOptionResponse(
        Long optionId, String name, String unitPrice, int quantityLimit, long orderedQuantity) {}
