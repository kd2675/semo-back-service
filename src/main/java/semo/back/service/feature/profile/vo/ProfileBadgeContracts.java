package semo.back.service.feature.profile.vo;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class ProfileBadgeContracts {
    private ProfileBadgeContracts() {}

    public record Badge(String id, String title, String category, int tier) {}

    public record FeaturedBadges(List<Badge> badges) {}

    public record UpdateFeaturedBadges(
            @NotNull @Size(max = 3)
                    List<@NotNull @Pattern(regexp = "[a-z0-9-]{1,60}") String> badgeIds) {}

    public enum TargetType {
        PROFILE,
        CLUB_PROFILE,
        CLUB_MEMBER
    }

    public record Target(
            @NotNull TargetType type,
            @NotNull @Positive @JsonDeserialize(using = WholeIdentifierDeserializer.class)
                    Long id) {}

    public record Lookup(@NotEmpty @Size(max = 100) List<@NotNull @Valid Target> targets) {}

    public record LookupResult(TargetType type, Long id, List<Badge> badges) {}
}
