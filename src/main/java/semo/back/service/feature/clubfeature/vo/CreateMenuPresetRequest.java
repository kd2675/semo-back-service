package semo.back.service.feature.clubfeature.vo;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateMenuPresetRequest(
        @NotBlank @Size(max = 40) String name,
        @NotNull @Size(min = 1, max = 64) List<@NotBlank @Size(max = 50) String> featureKeys
) {
}
