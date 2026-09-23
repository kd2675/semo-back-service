package semo.back.service.feature.handover.vo;

import java.time.LocalDateTime;

public record HandoverHistoryResponse(
        Long id,
        long revision,
        String actionCode,
        String statusCode,
        String title,
        String content,
        String positionName,
        String assignedName,
        String actorName,
        String actorMode,
        String reason,
        LocalDateTime recordedAt) {}
