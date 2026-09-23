package semo.back.service.feature.duty.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class DutyContracts {
    private DutyContracts() {}

    public record ShiftRequest(
            @NotBlank @Size(max = 120) String title,
            @Size(max = 200) String location,
            @NotBlank @Size(max = 1000) String instructions,
            @NotBlank String startsAt,
            @NotBlank String endsAt,
            @NotNull @Min(1) @Max(50) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer capacity,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record EventRequest(
            @NotBlank String operationKey,
            @NotBlank String actionCode,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion,
            @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long requestId,
            @JsonDeserialize(using = WholeIdentifierDeserializer.class) Long assignmentId,
            @NotBlank @Size(max = 1000) String note) {}

    public record Shift(
            Long id,
            String title,
            String location,
            String instructions,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            int capacity,
            long assignedCount,
            long vacancies,
            String statusCode,
            int version,
            boolean mine,
            boolean hasOpenReplacement,
            List<String> allowedActions) {}

    public record Assignment(
            Long id,
            Long profileId,
            String name,
            boolean mine,
            boolean canRequestReplacement,
            boolean canUnassign) {}

    public record Request(
            Long id,
            String kind,
            String statusCode,
            Long fromAssignmentId,
            String requesterName,
            String candidateName,
            String note,
            boolean mine,
            boolean offeredByMe,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<String> allowedActions) {}

    public record Event(
            Long id,
            Long shiftId,
            Long requestId,
            Long assignmentId,
            String actionCode,
            String fromStatusCode,
            String toStatusCode,
            String note,
            String actorName,
            String actorMode,
            String subjectName,
            int version,
            LocalDateTime createdAt) {}

    public record Detail(
            Shift shift,
            List<Assignment> assignments,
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
            List<Shift> shifts,
            boolean hasMore,
            long pendingCount,
            long overdueCount,
            long vacancyShiftCount,
            long reviewCount) {}
}
