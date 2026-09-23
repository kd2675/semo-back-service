package semo.back.service.feature.course.vo;

import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

import semo.back.service.common.json.WholeIdentifierDeserializer;

public final class CourseDtos {
    private CourseDtos() {}

    public record Command(
            @NotBlank @Size(max = 36) String requestKey,
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @Size(max = 1000) String reason) {}

    public record CohortInput(
            @NotBlank @Size(max = 36) String requestKey,
            @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 160) String title,
            @NotBlank @Size(max = 10000) String description,
            @Size(max = 2000) String paymentGuide) {}

    public record InstructorInput(
            @NotBlank @Size(max = 36) String requestKey,
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotNull @Positive @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long clubProfileId,
            @NotBlank @Size(max = 100) String displayName,
            @Size(max = 1000) String introduction,
            @Size(max = 200) String contactText,
            @NotBlank @Size(max = 1000) String reason) {}

    public record InstructorProfileInput(
            @NotBlank @Size(max = 36) String requestKey,
            @NotNull @PositiveOrZero @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long revision,
            @NotBlank @Size(max = 100) String displayName,
            @Size(max = 1000) String introduction,
            @Size(max = 200) String contactText) {}

    public record Page<T>(List<T> items, int page, boolean hasNext) {}

    public record Access(
            boolean canRead, boolean canManage, boolean canTeach, boolean hasTeaching) {}

    public record Summary(
            Long cohortId,
            String title,
            String description,
            String status,
            String instructorName) {}

    public record Home(Page<Summary> cohorts, Access access) {}

    public record Instructor(
            Long instructorId,
            Long clubProfileId,
            String name,
            String introduction,
            String contactText) {}

    public record Detail(
            Long cohortId,
            Long revision,
            String title,
            String description,
            String status,
            String paymentGuide,
            Instructor instructor,
            Access access) {}

    public record Member(Long clubProfileId, String name, String tagline, boolean self) {}

    public record Saved(Long cohortId) {}
}
