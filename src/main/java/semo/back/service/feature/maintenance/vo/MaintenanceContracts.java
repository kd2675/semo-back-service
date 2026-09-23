package semo.back.service.feature.maintenance.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class MaintenanceContracts {
    private MaintenanceContracts() {}

    public record FacilityRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 200) String location,
            @NotBlank @Size(max = 1000) String checklist,
            @NotNull @Min(1) @Max(365) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer inspectionIntervalDays,
            @NotNull LocalDate firstInspectionDueDate,
            boolean active,
            @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record InspectionRequest(
            @NotBlank String operationKey,
            @NotBlank String resultCode,
            @NotBlank @Size(max = 1000) String note,
            @NotNull LocalDate expectedDueDate,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion) {}

    public record TicketRequest(
            @NotBlank String operationKey,
            @NotNull Long facilityId,
            @NotBlank @Size(max = 160) String title,
            @NotBlank @Size(max = 1000) String description) {}

    public record EventRequest(
            @NotBlank String operationKey,
            @NotBlank String actionCode,
            @NotNull @Min(0) @JsonDeserialize(using = WholeNumberDeserializer.class)
                    Integer expectedVersion,
            Long assigneeId,
            @NotBlank @Size(max = 1000) String note) {}

    public record Assignee(Long id, String name) {}

    public record Facility(
            Long id,
            String name,
            String location,
            String checklist,
            int inspectionIntervalDays,
            LocalDate nextInspectionDueDate,
            LocalDateTime lastInspectedAt,
            boolean active,
            long openFaultCount,
            boolean inspectionDue,
            boolean inspectionOverdue,
            int version) {}

    public record Ticket(
            Long id,
            Long facilityId,
            String facilityName,
            String title,
            String description,
            String statusCode,
            String reporterName,
            Long assigneeId,
            String assigneeName,
            boolean mine,
            boolean assignedToMe,
            int version,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {}

    public record TicketEvent(
            Long id,
            Long ticketId,
            String actionCode,
            String note,
            String fromStatusCode,
            String toStatusCode,
            Long assigneeId,
            String assigneeName,
            String actorName,
            String actorMode,
            int version,
            LocalDateTime createdAt) {}

    public record TicketDetail(
            Ticket ticket, List<TicketEvent> events, boolean hasMore, int page) {}

    public record Inspection(
            Long id,
            Long facilityId,
            String facilityName,
            String checklist,
            String resultCode,
            String note,
            String actorName,
            String actorMode,
            LocalDateTime inspectedAt,
            LocalDate previousDueDate,
            LocalDate nextDueDate,
            Long ticketId) {}

    public record InspectionHistory(
            Facility facility, List<Inspection> inspections, boolean hasMore, int page) {}

    public record Home(
            Long clubId,
            String clubName,
            boolean canViewAdmin,
            boolean canManage,
            List<Facility> facilities,
            boolean hasMoreFacilities,
            List<Ticket> tickets,
            boolean hasMoreTickets,
            List<Assignee> assignees,
            long pendingCount,
            long overdueCount,
            long dueInspectionCount) {}
}
