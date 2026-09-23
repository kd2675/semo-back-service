package semo.back.service.feature.profile.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

public final class PersonalSpaceContracts {
    private PersonalSpaceContracts() {}

    public record Stats(
            long activeClubs,
            long joinedClubs,
            long attendanceCount,
            long volunteerMinutes,
            long recognitionCount,
            long activeMonths,
            long completedTodos) {}

    public record Challenge(
            String id,
            String title,
            String description,
            String rewardType,
            String category,
            long current,
            long target,
            String unit,
            boolean achieved,
            int tier,
            String evidenceLabel,
            LocalDateTime earnedAt) {}

    public record Overview(
            ProfileSummaryResponse profile, Stats stats, List<Challenge> challenges) {}

    public record PendingJoin(
            Long id, Long clubId, String clubName, boolean available, String themeKey) {}

    public record Activity(
            Long id,
            String kind,
            String title,
            String description,
            String status,
            LocalDateTime occurredAt,
            Long clubId,
            String clubName,
            boolean clubAvailable) {}

    public record Recognition(
            Long id,
            String title,
            String memberName,
            String status,
            LocalDateTime recognizedAt,
            LocalDate validUntil,
            Long clubId,
            String clubName) {}

    public record RecordPage<T>(List<T> items, int page, long totalCount, boolean hasNext) {}

    public record BadgeAcknowledgement(
            @NotEmpty @Size(max = 20) List<@NotBlank @Size(max = 60) String> badgeIds) {}

    public record UpdateProfile(
            @NotBlank @Size(max = 100) String displayName, @Size(max = 255) String tagline) {}
}
