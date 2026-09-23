package semo.back.service.feature.todo.vo;

import semo.back.service.common.exception.SemoException;

import java.util.Locale;
import java.util.Set;

/** Additional, combinable admin feed conditions; legacy filters remain supported. */
public record AdminTodoFilters(
        String query, String dueFilter, String assignmentModeFilter, Long assigneeProfileId) {

    public static AdminTodoFilters empty() {
        return new AdminTodoFilters(null, null, null, null);
    }

    public AdminTodoFilters normalized() {
        String text = query == null ? "" : query.trim();

        if (text.length() > 100) {
            throw new SemoException.ValidationException("업무 검색어는 100자 이하여야 합니다.");
        }
        if (assigneeProfileId != null && assigneeProfileId <= 0) {
            throw new SemoException.ValidationException("담당자 필터가 올바르지 않습니다.");
        }

        return new AdminTodoFilters(
                text,
                option(
                        dueFilter,
                        Set.of("ALL", "OVERDUE", "TODAY", "NEXT_7_DAYS", "NO_DUE"),
                        "마감일"),
                option(
                        assignmentModeFilter,
                        Set.of("ALL", "DIRECT_ASSIGN", "OPEN_SUPPORT"),
                        "모집 방식"),
                assigneeProfileId);
    }

    public String searchPattern() {
        return "%"
                + query.toLowerCase(Locale.ROOT)
                        .replace("!", "!!")
                        .replace("%", "!%")
                        .replace("_", "!_")
                + "%";
    }

    private static String option(String value, Set<String> allowed, String label) {
        String normalized =
                value == null || value.isBlank() ? "ALL" : value.trim().toUpperCase(Locale.ROOT);

        if (!allowed.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 " + label + " 필터입니다.");
        }

        return normalized;
    }
}
