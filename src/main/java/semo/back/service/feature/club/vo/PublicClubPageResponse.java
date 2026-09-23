package semo.back.service.feature.club.vo;

import java.util.List;

public record PublicClubPageResponse(
        String query,
        int page,
        long totalCount,
        boolean hasNext,
        List<PublicClubSummaryResponse> clubs) {}
