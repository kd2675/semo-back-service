package semo.back.service.feature.clubfeature.vo;

import java.time.LocalDateTime;
import java.util.List;

public record MenuPresetResponse(
        Long menuPresetId, String name, List<String> featureKeys, LocalDateTime createdAt) {}
