package semo.back.service.feature.clubfeature.vo;

import jakarta.validation.constraints.NotBlank;

public record ApplyClubStarterRequest(@NotBlank String starterKey) { }
