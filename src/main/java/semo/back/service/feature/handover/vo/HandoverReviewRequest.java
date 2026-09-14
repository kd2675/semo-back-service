package semo.back.service.feature.handover.vo;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record HandoverReviewRequest(@NotNull Long revision, @Size(max = 1000) String reason) {}
