package semo.back.service.feature.qa.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

import semo.back.service.common.json.*;

public final class QaDtos {
    private QaDtos() {}

    public record QuestionRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 5000) String body,
            @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record AnswerRequest(
            @NotBlank @Size(max = 5000) String body,
            @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record ActionRequest(
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @Positive @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long answerId,
            @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long answerRevision,
            @Size(max = 3000) String note,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record ModerationRequest(
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotNull @JsonDeserialize(using = StrictBooleanDeserializer.class) Boolean hidden,
            @NotBlank @Size(max = 1000) String reason,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record Summary(
            Long questionId,
            String title,
            String authorName,
            String status,
            boolean hidden,
            boolean mine,
            long answerCount,
            LocalDateTime createdAt) {}

    public record Page(List<Summary> items, int page, boolean hasNext, boolean canModerate) {}

    public record Answer(
            Long answerId,
            Long revision,
            String authorName,
            String body,
            boolean acceptedOnce,
            boolean hidden,
            String moderationReason,
            LocalDateTime createdAt,
            boolean mine,
            boolean canEdit,
            boolean canAccept) {}

    public record Event(
            Long eventId,
            String type,
            String actorName,
            Long answerId,
            String note,
            LocalDateTime createdAt) {}

    public record Detail(
            Long questionId,
            Long revision,
            String title,
            String body,
            String authorName,
            String status,
            boolean hidden,
            String moderationReason,
            LocalDateTime createdAt,
            boolean mine,
            boolean canEdit,
            boolean canAnswer,
            boolean canResolve,
            boolean canFollowUp,
            boolean canModerate,
            Answer acceptedAnswer,
            List<Answer> answers,
            int answerPage,
            boolean hasMoreAnswers,
            List<Event> history,
            int historyPage,
            boolean hasMoreHistory) {}
}
