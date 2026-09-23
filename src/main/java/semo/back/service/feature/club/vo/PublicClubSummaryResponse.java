package semo.back.service.feature.club.vo;

import java.util.List;

public record PublicClubSummaryResponse(
        Long clubId,
        String name,
        String description,
        String activityCategory,
        List<String> activityTags,
        String regionLabel,
        String membershipPolicy,
        int activeMemberCount,
        String imageUrl,
        String thumbnailUrl,
        String themeKey,
        String summary,
        String affiliationType,
        ClubParticipationInfo participationInfo) {}
