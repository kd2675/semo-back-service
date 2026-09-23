package semo.back.service.feature.profile.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class ShowcaseContracts {
    private ShowcaseContracts() {}

    public record UpdateShowcase(
            @NotNull @Size(max = 3) List<@NotBlank @Size(max = 60) String> featuredIds,
            @Size(max = 60) String goalId) {}

    public record ShowcaseSettings(List<String> featuredIds, String goalId) {}

    public record ShareSelection(
            @NotNull @Size(max = 3) List<@NotBlank @Size(max = 60) String> trophyIds,
            boolean shareActivitySummary) {}

    public record SharedTrophy(
            String id,
            String title,
            String description,
            String rewardType,
            String category,
            long target,
            String unit,
            int tier,
            String evidenceLabel,
            LocalDateTime earnedAt) {}

    public record ActivitySummary(
            long attendanceCount,
            long activeMonths,
            long volunteerMinutes,
            long recognitionCount,
            long completedTodos) {}

    public record ApplicantShowcase(
            String displayName,
            String tagline,
            boolean shared,
            List<SharedTrophy> trophies,
            ActivitySummary summary,
            LocalDateTime sharedAt,
            List<ProfileBadgeContracts.Badge> profileBadges) {}

    public record MyApplicationShowcase(ShareSelection selection, ApplicantShowcase preview) {}
}
