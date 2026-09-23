package semo.back.service.feature.consumable.vo;

import java.time.LocalDateTime;
import java.util.List;

import tools.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;

public final class ConsumableContracts {
    private ConsumableContracts() {}

    public record CatalogRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 1000) String description,
            @Size(max = 200) String location,
            @NotBlank @Size(max = 20) String unit,
            @NotNull @Min(0) @Max(1000000) @JsonDeserialize(using = WholeQuantityDeserializer.class)
                    Integer lowStockThreshold,
            boolean active) {}

    public record RequestCreate(
            @NotNull Long itemId,
            @NotNull @Min(1) @Max(1000000) @JsonDeserialize(using = WholeQuantityDeserializer.class)
                    Integer quantity,
            @NotBlank @Size(max = 500) String purpose) {}

    public record StatusRequest(@NotBlank String statusCode, @Size(max = 500) String note) {}

    public record MovementRequest(
            @NotBlank String operationKey,
            @NotBlank String typeCode,
            @NotNull @Min(0) @Max(1000000) @JsonDeserialize(using = WholeQuantityDeserializer.class)
                    Integer quantity,
            @Min(0) @Max(1000000) @JsonDeserialize(using = WholeQuantityDeserializer.class)
                    Integer expectedQuantity,
            @NotBlank @Size(max = 500) String reason) {}

    public record Item(
            Long id,
            String name,
            String description,
            String location,
            String unit,
            int quantity,
            int lowStockThreshold,
            boolean active,
            boolean lowStock) {}

    public record RequestRow(
            Long id,
            Long itemId,
            String itemName,
            String unit,
            int quantity,
            String purpose,
            String statusCode,
            String requesterName,
            String reviewNote,
            LocalDateTime createdAt,
            LocalDateTime processedAt,
            boolean mine) {}

    public record Movement(
            Long id,
            Long itemId,
            String itemName,
            String unit,
            String typeCode,
            int delta,
            int balanceAfter,
            String reason,
            Long requestId,
            String actorName,
            String actorMode,
            LocalDateTime createdAt) {}

    public record MovementHistory(Item item, List<Movement> movements, boolean hasMore, int page) {}

    public record Home(
            Long clubId,
            String clubName,
            boolean canViewAdmin,
            boolean canManage,
            List<Item> items,
            boolean hasMoreItems,
            List<RequestRow> requests,
            boolean hasMoreRequests,
            long pendingCount,
            long lowStockCount) {}
}
