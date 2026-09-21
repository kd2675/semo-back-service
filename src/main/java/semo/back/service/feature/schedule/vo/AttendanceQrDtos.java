package semo.back.service.feature.schedule.vo;

import jakarta.validation.constraints.*;

public final class AttendanceQrDtos {
    private AttendanceQrDtos() {}

    public record TokenRequest(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token) {}

    public record Session(String token, String expiresAt, boolean active) {}

    public record CheckIn(
            Long eventId,
            String eventTitle,
            String displayName,
            String attendanceStatus,
            String checkedInAt,
            boolean canCheckIn) {}
}
