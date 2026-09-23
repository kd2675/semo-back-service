package semo.back.service.feature.equipment.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;

public final class EquipmentContracts {
    private EquipmentContracts() {}

    public record CatalogRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 1000) String description,
            @Size(max = 200) String location,
            boolean active) {}

    public record LoanRequest(
            @NotNull Long equipmentItemId,
            @NotNull LocalDateTime dueAt,
            @NotBlank @Size(max = 500) String purpose) {}

    public record StatusRequest(@NotBlank String statusCode, @Size(max = 500) String note) {}

    public record Item(
            Long id,
            String name,
            String description,
            String location,
            boolean active,
            boolean available,
            boolean hasActiveRequest) {}

    public record Loan(
            Long id,
            Long equipmentItemId,
            String itemName,
            String requesterName,
            String statusCode,
            LocalDateTime dueAt,
            String purpose,
            String reviewNote,
            LocalDateTime createdAt,
            LocalDateTime processedAt,
            boolean mine,
            boolean overdue) {}

    public record Home(
            Long clubId,
            boolean canViewAdmin,
            boolean canManage,
            List<Item> items,
            boolean hasMoreItems,
            List<Loan> requests,
            boolean hasMoreRequests,
            long pendingCount,
            long overdueCount) {}
}
