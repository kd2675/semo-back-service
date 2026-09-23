package semo.back.service.feature.club.vo;

/** Public discovery fields and only the requesting user's membership state. */
public record ClubJoinPreviewResponse(
        ClubDiscoverSummaryResponse club, String membershipStatus, String clubNumber) {}
