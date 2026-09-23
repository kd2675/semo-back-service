package semo.back.service.feature.manitto.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

import semo.back.service.common.json.WholeIdentifierDeserializer;

public final class ManittoDtos {
    private ManittoDtos() {}

    public record CreateInput(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 3000) String description,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record Pair(
            @NotNull @Positive @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long firstProfileId,
            @NotNull @Positive @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long secondProfileId) {}

    public record ActionInput(
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 36) String requestKey,
            @Size(max = 1000) String note,
            @Size(max = 500) List<@NotNull @Valid Pair> exclusions,
            @JsonDeserialize(using = semo.back.service.common.json.StrictBooleanDeserializer.class)
                    Boolean agreed) {}

    public record Summary(Long manittoId, String title, String status, long participantCount) {}

    public record Page(List<Summary> items, int page, boolean hasNext, boolean canCreate) {}

    public record Participant(Long profileId, String name, boolean confirmed) {}

    public record Match(String giver, String receiver) {}

    public record Event(
            Long eventId, String type, String actorName, String note, LocalDateTime createdAt) {}

    public record Detail(
            Long manittoId,
            Long revision,
            String title,
            String description,
            String status,
            long participantCount,
            boolean joined,
            boolean canManage,
            boolean canJoin,
            boolean canWithdraw,
            boolean canConfirm,
            String myTarget,
            List<Participant> participants,
            List<Pair> exclusions,
            List<Match> matches,
            List<Event> history,
            int page,
            boolean hasNext) {}
}
