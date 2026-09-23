package semo.back.service.feature.recordsearch.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class RecordSearchContracts {
    private RecordSearchContracts() {}

    public record ClubOption(Long clubId, String name) {}

    public record Item(
            String key,
            Long clubId,
            String clubName,
            String kind,
            String label,
            String title,
            String excerpt,
            LocalDateTime recordedAt,
            String dateLabel,
            String href) {}

    public record Result(
            List<Item> items,
            int page,
            boolean hasNext,
            List<ClubOption> clubs,
            List<String> terms,
            LocalDate from,
            LocalDate to,
            String periodHint) {}
}
