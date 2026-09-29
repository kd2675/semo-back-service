package semo.back.service.feature.finance.vo;

import java.math.BigDecimal;
import java.util.List;

public record ClubFinanceExpenseFeedResponse(
        Long clubId,
        String clubName,
        List<ClubFinanceExpenseResponse> items,
        int page,
        boolean hasNext,
        long totalCount,
        BigDecimal totalAmount) {}
