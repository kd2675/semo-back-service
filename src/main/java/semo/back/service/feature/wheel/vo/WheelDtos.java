package semo.back.service.feature.wheel.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

import semo.back.service.common.json.WholeIdentifierDeserializer;

public final class WheelDtos {
    private WheelDtos() {}

    public record SaveRequest(
            @NotBlank @Size(max = 100) String title,
            @NotNull @Size(max = 2000) String description,
            @NotNull @Size(min = 2, max = 30) List<@NotBlank @Size(max = 80) String> candidates,
            @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record ActionRequest(
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record Summary(Long wheelId, String title, String status, long spinCount) {}

    public record Page(List<Summary> items, int page, boolean hasNext, boolean canCreate) {}

    public record Spin(
            Long eventId,
            long number,
            String title,
            List<String> candidates,
            int selectedIndex,
            String selected,
            String actorName,
            LocalDateTime createdAt) {}

    public record Detail(
            Long wheelId,
            Long revision,
            String title,
            String description,
            List<String> candidates,
            String status,
            long spinCount,
            boolean canManage,
            boolean canSpin,
            List<Spin> history,
            int page,
            boolean hasNext) {}
}
