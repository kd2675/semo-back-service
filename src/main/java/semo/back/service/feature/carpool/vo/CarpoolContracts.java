package semo.back.service.feature.carpool.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class CarpoolContracts {
    private CarpoolContracts() {}

    public record RideRequest(
            @NotBlank @Size(max = 120) String title,
            @NotBlank @Size(max = 120) String originArea,
            @NotBlank @Size(max = 120) String destinationArea,
            @NotBlank @Size(max = 1000) String instructions,
            @NotBlank @Size(max = 2000) String meetingDetails,
            @NotBlank String departsAt,
            @NotBlank String arrivesAt,
            @NotNull @Min(1) @Max(8) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer passengerSeats,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {

        @Override
        public String toString() {
            return "RideRequest[metadata supplied]";
        }
    }

    public record EventRequest(
            @NotBlank String operationKey,
            @NotBlank String actionCode,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion,
            @Min(1) @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long requestId,
            @NotBlank @Size(max = 1000) String note) {}

    public record Ride(
            Long id,
            String title,
            String originArea,
            String destinationArea,
            String instructions,
            LocalDateTime departsAt,
            LocalDateTime arrivesAt,
            int passengerSeats,
            long approvedCount,
            long availableSeats,
            String statusCode,
            int version,
            Long driverClubProfileId,
            String driverName,
            boolean isDriver,
            boolean mine,
            boolean canSeeMeetingDetails,
            List<String> allowedActions) {}

    public record Request(
            Long id,
            Long riderClubProfileId,
            String riderName,
            String note,
            String statusCode,
            boolean mine,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<String> allowedActions) {}

    public record Event(
            Long id,
            Long rideId,
            Long requestId,
            String actionCode,
            String fromStatusCode,
            String toStatusCode,
            String note,
            String actorName,
            String actorMode,
            String subjectName,
            int version,
            LocalDateTime createdAt) {}

    public record Meeting(Long rideId, String meetingDetails) {

        @Override
        public String toString() {
            return "Meeting[rideId=" + rideId + ", private content omitted]";
        }
    }

    public record Detail(
            Ride ride,
            List<Request> requests,
            List<Event> events,
            boolean hasMoreRequests,
            boolean hasMoreEvents,
            int requestPage,
            int eventPage,
            boolean canViewAdmin,
            boolean canManage) {}

    public record Home(
            Long clubId,
            String clubName,
            boolean canViewAdmin,
            boolean canManage,
            LocalDateTime serverNow,
            List<Ride> rides,
            boolean hasMore,
            long pendingCount,
            long overdueCount,
            long reviewCount) {}
}
