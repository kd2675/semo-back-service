package semo.back.service.feature.lostfound.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class LostFoundDtos {
    private LostFoundDtos() {}

    public record CreateItem(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 2000) String description,
            @NotBlank @Size(max = 200) String foundPlace,
            @NotNull @PastOrPresent LocalDate foundDate) {}

    public record CreateClaim(
            @NotBlank @Size(max = 2000) String evidence,
            @NotBlank @Size(max = 200) String contactHint) {}

    public record ReviewClaim(@NotBlank String decision, @Size(max = 1000) String note) {}

    public record ItemAction(
            @NotNull @PositiveOrZero Long revision, @Size(max = 1000) String reason) {}

    public record Item(
            Long itemId,
            String title,
            String description,
            String foundPlace,
            LocalDate foundDate,
            String statusCode,
            String closureReason,
            LocalDateTime handedOverAt,
            Long revision,
            boolean foundByMe,
            boolean canOperate,
            boolean canManage,
            Claim myClaim) {}

    public record ItemPage(
            List<Item> items, int page, boolean hasNext, boolean canOperate, boolean canManage) {}

    public record Claim(
            Long claimId,
            Long itemId,
            String evidence,
            String contactHint,
            String statusCode,
            String reviewNote,
            String claimantDisplayName,
            boolean mine,
            LocalDateTime createdAt) {}

    public record ClaimPage(List<Claim> items, int page, boolean hasNext) {}
}
