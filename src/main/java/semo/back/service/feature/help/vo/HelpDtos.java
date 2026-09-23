package semo.back.service.feature.help.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

import semo.back.service.common.json.WholeIdentifierDeserializer;

public final class HelpDtos {
    private HelpDtos() {}

    public record RequestInput(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 5000) String body,
            @Size(max = 200) String location,
            LocalDate helpDate,
            @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record ActionInput(
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @Positive @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long offerId,
            @Size(max = 2000) String note,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record Summary(
            Long helpRequestId,
            String title,
            String authorName,
            String status,
            String location,
            LocalDate helpDate,
            boolean mine,
            long offerCount,
            LocalDateTime createdAt) {}

    public record Page(List<Summary> items, int page, boolean hasNext) {}

    public record Offer(
            Long offerId,
            String authorName,
            String body,
            String status,
            boolean mine,
            boolean canSelect,
            boolean canWithdraw) {}

    public record Event(
            Long eventId, String type, String actorName, String note, LocalDateTime createdAt) {}

    public record Detail(
            Long helpRequestId,
            Long revision,
            String title,
            String body,
            String authorName,
            String status,
            String location,
            LocalDate helpDate,
            LocalDateTime createdAt,
            boolean mine,
            boolean canEdit,
            boolean canOffer,
            boolean canStart,
            boolean canRequestCompletion,
            boolean canConfirm,
            boolean canCancel,
            Offer selectedOffer,
            List<Offer> offers,
            int offerPage,
            boolean hasMoreOffers,
            List<Event> history,
            int historyPage,
            boolean hasMoreHistory) {}
}
