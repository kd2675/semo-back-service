package semo.back.service.feature.position.vo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Changes only the named positions; unrelated duties and membership roles are preserved. */
public record ClubPositionAssignmentRequest(
        @NotEmpty @Size(max = 50) List<@NotNull @Valid Change> changes,
        @Size(max = 64) String revision
) {
    public record Change(
            @NotNull @Positive Long clubMemberId,
            @NotNull @Size(max = 50) List<@NotNull @Positive Long> addPositionIds,
            @NotNull @Size(max = 50) List<@NotNull @Positive Long> removePositionIds
    ) {}
}
