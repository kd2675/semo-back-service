package semo.back.service.feature.handover.vo;

import java.util.List;

public record RoleRecordsResponse(
        List<HandoverPositionOptionResponse> positions,
        List<Long> myPositionIds,
        List<ClubOperatingTermResponse> terms,
        List<ClubHandoverNoteResponse> items,
        boolean hasNext,
        int page,
        Long currentClubProfileId,
        boolean canManage) {}
