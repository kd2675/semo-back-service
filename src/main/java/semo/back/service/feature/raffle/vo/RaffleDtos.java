package semo.back.service.feature.raffle.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

import semo.back.service.common.json.*;

public final class RaffleDtos {
    private RaffleDtos() {}

    public record DraftRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 3000) String prizeDescription,
            @NotBlank @Size(max = 3000) String rules,
            @NotNull @Min(1) @Max(100) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer winnerCount,
            @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record ActionRequest(
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @Positive @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long selectionId,
            @Size(max = 1000) String reason,
            @JsonDeserialize(using = StrictBooleanDeserializer.class) Boolean agree,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record Summary(Long raffleId, String title, String status, int winnerCount) {}

    public record Page(List<Summary> items, int page, boolean hasNext, boolean canManage) {}

    public record Entry(
            Long entryId,
            Long revision,
            String displayName,
            boolean entered,
            LocalDateTime updatedAt) {}

    public record Winner(
            Long selectionId,
            int slotNumber,
            String displayName,
            boolean currentWinner,
            Long replacesSelectionId,
            LocalDateTime confirmedAt,
            boolean mine,
            boolean canConfirm) {}

    public record Round(
            Long roundId,
            int number,
            String reason,
            int eligibleCount,
            int selectedCount,
            LocalDateTime drawnAt,
            List<Winner> winners) {}

    public record Detail(
            Long raffleId,
            Long revision,
            String title,
            String prizeDescription,
            String rules,
            int winnerCount,
            String status,
            LocalDateTime publishedAt,
            LocalDateTime closedAt,
            String cancellationReason,
            long entryCount,
            long eligibleCount,
            Entry myEntry,
            List<Winner> winners,
            List<Round> rounds,
            int roundPage,
            boolean hasMoreRounds,
            boolean canManage) {}

    public record EntryPage(List<Entry> items, int page, boolean hasNext) {}
}
