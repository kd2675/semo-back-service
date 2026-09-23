package semo.back.service.feature.survey.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

import semo.back.service.common.json.*;

public final class SurveyDtos {
    private SurveyDtos() {}

    public record QuestionInput(
            @NotBlank String type,
            @NotBlank @Size(max = 500) String prompt,
            @NotNull @JsonDeserialize(using = StrictBooleanDeserializer.class) Boolean required,
            @NotNull @Size(max = 10) List<@NotBlank @Size(max = 200) String> options) {}

    public record DraftRequest(
            @NotBlank @Size(max = 200) String title,
            @NotNull @Size(max = 3000) String description,
            @NotNull @Size(min = 1, max = 30) List<@NotNull @Valid QuestionInput> questions,
            @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record ActionRequest(
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision) {}

    public record AnswerInput(
            @NotNull @Positive @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long questionId,
            @NotNull
                    @Size(max = 10)
                    @JsonDeserialize(contentUsing = WholeIdentifierDeserializer.class)
                    List<Long> optionIds,
            @Size(max = 2000) String text,
            @JsonDeserialize(using = WholeNumberDeserializer.class) Integer rating) {}

    public record SubmitRequest(
            @NotNull @Size(max = 30) List<@NotNull @Valid AnswerInput> answers,
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 36) String requestKey) {}

    public record Option(Long optionId, String label) {}

    public record Question(
            Long questionId, String type, String prompt, boolean required, List<Option> options) {}

    public record Response(Long revision, LocalDateTime submittedAt, List<AnswerInput> answers) {}

    public record Summary(
            Long surveyId,
            String title,
            String status,
            LocalDateTime publishedAt,
            boolean responded) {}

    public record Page(List<Summary> items, int page, boolean hasNext, boolean canManage) {}

    public record Detail(
            Long surveyId,
            Long revision,
            String title,
            String description,
            String status,
            LocalDateTime publishedAt,
            LocalDateTime closedAt,
            List<Question> questions,
            Response response,
            boolean canManage) {}

    public record ChoiceCount(Long optionId, String label, long count) {}

    public record RatingCount(int rating, long count) {}

    public record QuestionResult(
            Long questionId,
            long answered,
            Double average,
            List<ChoiceCount> choices,
            List<RatingCount> ratings) {}

    public record Results(long responses, List<QuestionResult> questions) {}

    public record TextAnswer(
            Long responseId, String memberName, String text, LocalDateTime submittedAt) {}

    public record TextPage(List<TextAnswer> items, int page, boolean hasNext) {}
}
