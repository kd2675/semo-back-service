package semo.back.service.feature.poll.vo;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

import semo.back.service.common.json.*;

public final class VoteReminderDtos {
    private VoteReminderDtos() {}

    public record Configure(
            @NotNull @JsonDeserialize(using = StrictBooleanDeserializer.class) Boolean enabled,
            @NotNull @JsonDeserialize(using = WholeNumberDeserializer.class) Integer minutesBefore,
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision) {}

    public record Setting(
            boolean enabled,
            int minutesBefore,
            long revision,
            String scheduledAt,
            String completedAt,
            boolean canEdit) {}
}
