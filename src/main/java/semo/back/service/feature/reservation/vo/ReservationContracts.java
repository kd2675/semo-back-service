package semo.back.service.feature.reservation.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;

public final class ReservationContracts {
    private ReservationContracts() {}

    public record CatalogRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 1000) String description,
            @Size(max = 200) String location,
            boolean active) {}

    public record BookingRequest(
            @NotNull Long reservationSpaceId,
            @NotNull LocalDateTime startAt,
            @NotNull LocalDateTime endAt,
            @NotBlank @Size(max = 500) String purpose) {}

    public record StatusRequest(@NotBlank String statusCode, @Size(max = 500) String note) {}

    public record Space(
            Long id, String name, String description, String location, boolean active) {}

    public record Booking(
            Long id,
            Long reservationSpaceId,
            String spaceName,
            String requesterName,
            String statusCode,
            LocalDateTime startAt,
            LocalDateTime endAt,
            String purpose,
            String reviewNote,
            LocalDateTime createdAt,
            LocalDateTime processedAt,
            boolean mine) {}

    public record Slot(
            Long id,
            Long reservationSpaceId,
            String spaceName,
            LocalDateTime startAt,
            LocalDateTime endAt) {}

    public record Home(
            Long clubId,
            boolean canViewAdmin,
            boolean canManage,
            List<Space> spaces,
            boolean hasMoreSpaces,
            List<Booking> requests,
            boolean hasMoreRequests,
            List<Slot> slots,
            boolean hasMoreSlots,
            long pendingCount) {}
}
