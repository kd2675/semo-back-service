package semo.back.service.feature.recordsearch.biz;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import semo.back.service.common.exception.SemoException;

/** Small, explicit Korean period vocabulary; does not guess semantic matches. */
public record RecordSearchQuery(
        List<String> terms,
        Long clubId,
        String kind,
        LocalDate from,
        LocalDate to,
        String periodHint,
        int page) {

    public static RecordSearchQuery parse(
            String raw,
            Long clubId,
            String kind,
            LocalDate from,
            LocalDate to,
            int page,
            LocalDate today) {
        String query = raw == null ? "" : raw.strip();

        if (query.length() > 100 || page < 0 || page > 1000 || clubId != null && clubId <= 0) {
            invalid("검색어는 100자 이내로 입력하고 검색 조건을 확인해주세요.");
        }

        String type = kind == null ? "ALL" : kind;

        if (!Set.of("ALL", "NOTICE", "SCHEDULE", "DECISION", "FINANCE").contains(type)) {
            invalid("검색 종류를 확인해주세요.");
        }

        List<String> terms = new ArrayList<>();
        String period = null;

        for (String token : query.split("\\s+")) {
            if (token.isBlank()) {
                continue;
            }

            if (Set.of("오늘", "어제", "이번주", "지난주", "이번달", "지난달", "최근7일", "최근30일").contains(token)) {
                if (period != null && !period.equals(token)) {
                    invalid("기간 표현은 하나만 입력해주세요.");
                }

                period = token;
            } else {
                terms.add(token.toLowerCase(Locale.ROOT));
            }
        }

        if (terms.size() > 10) {
            invalid("검색어는 10개 단어 이내로 입력해주세요.");
        }

        String hint = null;

        if (from == null && to == null && period != null) {
            LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

            from =
                    switch (period) {
                        case "어제" -> today.minusDays(1);
                        case "이번주" -> monday;
                        case "지난주" -> monday.minusWeeks(1);
                        case "이번달" -> today.withDayOfMonth(1);
                        case "지난달" -> today.minusMonths(1).withDayOfMonth(1);
                        case "최근7일" -> today.minusDays(6);
                        case "최근30일" -> today.minusDays(29);
                        default -> today;
                    };
            to =
                    switch (period) {
                        case "어제" -> from;
                        case "지난주" -> monday.minusDays(1);
                        case "이번주" -> monday.plusDays(6);
                        case "이번달" -> today.with(TemporalAdjusters.lastDayOfMonth());
                        case "지난달" -> today.withDayOfMonth(1).minusDays(1);
                        default -> today;
                    };
            hint = period;
        } else if (period != null) {
            hint = "직접 선택한 기간 우선";
        }

        if (from != null && (from.getYear() < 1000 || from.getYear() > 9998)
                || to != null && (to.getYear() < 1000 || to.getYear() > 9998)
                || from != null && to != null && from.isAfter(to)) {
            invalid("시작일과 종료일을 확인해주세요.");
        }

        return new RecordSearchQuery(
                terms.stream().distinct().toList(), clubId, type, from, to, hint, page);
    }

    private static void invalid(String message) {
        throw new SemoException.ValidationException(message);
    }
}
