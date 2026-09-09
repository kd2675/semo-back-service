package semo.back.service.feature.groupbuy.vo;

import java.math.BigDecimal;

public record GroupBuyOptionRequest(String name, BigDecimal unitPrice, Integer quantityLimit) {
}
