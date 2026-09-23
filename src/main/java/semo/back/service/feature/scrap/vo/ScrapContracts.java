package semo.back.service.feature.scrap.vo;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.*;

public final class ScrapContracts {
    private ScrapContracts() {}

    public record FolderInput(
            @NotBlank @Size(max = 40) String name, @PositiveOrZero Long revision) {}

    public record Folder(Long folderId, String name, long revision) {}

    public record Create(
            @NotBlank @Size(max = 36) String requestKey,
            @NotBlank @Size(max = 50) String kind,
            @Positive Long clubId,
            @Positive Long resourceId,
            @Positive Long folderId,
            @Size(max = 200) String title,
            @Size(max = 500) String address,
            @Size(max = 2000) String url,
            @Size(max = 3000) String note) {}

    public record Edit(
            @NotNull @PositiveOrZero Long revision,
            @Positive Long folderId,
            @Size(max = 200) String title,
            @Size(max = 500) String address,
            @Size(max = 2000) String url,
            @Size(max = 3000) String note) {}

    public record Item(
            Long scrapId,
            Long folderId,
            Long clubId,
            String clubName,
            String kind,
            String label,
            Long resourceId,
            String title,
            String address,
            String href,
            String note,
            boolean available,
            long revision,
            LocalDateTime savedAt) {}

    public record Lookup(Item item) {}

    public record Page(List<Item> items, int page, boolean hasNext) {}

    public record Source(String title, String href, String clubName, String label) {}
}
