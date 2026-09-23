package semo.back.service.feature.todo.biz.support;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.TodoItem;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;

@Component
public class ClubTodoCommandSupport {
    private static final String STATUS_OPEN = "OPEN";
    private static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final String STATUS_CANCELED = "CANCELED";
    private static final String STATUS_REOPEN = "REOPEN";

    private static final Set<String> ALLOWED_TODO_TYPES = Set.of("VOLUNTEER", "OPERATIONS");
    private static final Set<String> ALLOWED_PRIORITY_CODES =
            Set.of("LOW", "NORMAL", "HIGH", "URGENT");
    private static final Set<String> ALLOWED_ASSIGNMENT_MODES =
            Set.of("DIRECT_ASSIGN", "OPEN_SUPPORT");
    private static final Set<String> ALLOWED_RECURRENCE_FREQUENCIES =
            Set.of("NONE", "WEEKLY", "MONTHLY");
    private static final Set<String> TERMINAL_STATUSES = Set.of(STATUS_COMPLETED, STATUS_CANCELED);
    private static final Set<String> ADMIN_FILTERABLE_STATUSES =
            Set.of(
                    STATUS_OPEN,
                    STATUS_IN_PROGRESS,
                    STATUS_COMPLETED,
                    STATUS_CANCELED,
                    "UNFINISHED",
                    "OVERDUE");
    private static final Set<String> ALLOWED_STATUS_ACTIONS =
            Set.of(
                    STATUS_OPEN,
                    STATUS_IN_PROGRESS,
                    STATUS_COMPLETED,
                    STATUS_CANCELED,
                    STATUS_REOPEN);
    private static final Set<String> ALLOWED_ASSIGNMENT_FILTERS =
            Set.of("ALL", "ASSIGNED", "UNASSIGNED", "OPEN_SUPPORT", "DIRECT_ASSIGN");
    private static final Set<String> ALLOWED_APPLICATION_FILTERS =
            Set.of("ALL", "APPLIED", "SELECTED", "REJECTED", "WITHDRAWN");
    private static final Set<String> ALLOWED_APPLICATION_REVIEW_STATUSES =
            Set.of("SELECTED", "REJECTED");
    private static final int DEFAULT_ADMIN_PAGE_SIZE = 12;
    private static final int MAX_ADMIN_PAGE_SIZE = 30;
    private static final DateTimeFormatter REQUEST_DATE_TIME_FORMATTER =
            DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    public String normalizeTitle(String title) {
        String normalized = trimToNull(title);

        if (normalized == null) {
            throw new SemoException.ValidationException("업무 이름은 필수입니다.");
        }
        if (normalized.length() > 150) {
            throw new SemoException.ValidationException("업무 이름은 150자 이하여야 합니다.");
        }

        return normalized;
    }

    public String normalizeTodoType(String todoType) {
        String normalized = normalizeUpperCase(todoType, "업무 유형은 필수입니다.");

        if (!ALLOWED_TODO_TYPES.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 업무 유형입니다.");
        }

        return normalized;
    }

    public String normalizeAssignmentMode(String assignmentMode) {
        String normalized = normalizeUpperCase(assignmentMode, "배정 방식은 필수입니다.");

        if (!ALLOWED_ASSIGNMENT_MODES.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 배정 방식입니다.");
        }

        return normalized;
    }

    public String normalizePriorityCode(String priorityCode) {
        String normalized = trimToNull(priorityCode);

        if (normalized == null) {
            return "NORMAL";
        }

        normalized = normalized.toUpperCase(Locale.ROOT);

        if (!ALLOWED_PRIORITY_CODES.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 업무 우선순위입니다.");
        }

        return normalized;
    }

    public int normalizeRecruitmentCapacity(Integer recruitmentCapacity) {
        if (recruitmentCapacity == null) {
            return 1;
        }

        if (recruitmentCapacity < 1 || recruitmentCapacity > 100) {
            throw new SemoException.ValidationException("모집 인원은 1명 이상 100명 이하여야 합니다.");
        }

        return recruitmentCapacity;
    }

    public String normalizeRecurrenceFrequency(String recurrenceFrequency) {
        String normalized = trimToNull(recurrenceFrequency);

        if (normalized == null) {
            return "NONE";
        }

        normalized = normalized.toUpperCase(Locale.ROOT);

        if (!ALLOWED_RECURRENCE_FREQUENCIES.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 반복 주기입니다.");
        }

        return normalized;
    }

    public int normalizeRecurrenceInterval(String recurrenceFrequency, Integer recurrenceInterval) {
        if ("NONE".equals(recurrenceFrequency)) {
            return 1;
        }

        int normalized = recurrenceInterval == null ? 1 : recurrenceInterval;

        if (normalized < 1 || normalized > 12) {
            throw new SemoException.ValidationException("반복 간격은 1 이상 12 이하여야 합니다.");
        }

        return normalized;
    }

    public LocalDate parseDate(String value, String errorMessage) {
        String normalized = trimToNull(value);

        if (normalized == null) {
            return null;
        }

        try {
            return LocalDate.parse(normalized);
        } catch (DateTimeParseException exception) {
            throw new SemoException.ValidationException(errorMessage);
        }
    }

    public void validateWorkWindow(LocalDateTime workStartAt, LocalDateTime workEndAt) {
        if (workStartAt == null && workEndAt != null) {
            throw new SemoException.ValidationException("업무 종료 시간을 정하려면 시작 시간도 필요합니다.");
        }
        if (workStartAt != null && workEndAt != null && !workEndAt.isAfter(workStartAt)) {
            throw new SemoException.ValidationException("업무 종료 시간은 시작 시간보다 뒤여야 합니다.");
        }
    }

    public String normalizeStatusCode(String statusCode) {
        String normalized = normalizeUpperCase(statusCode, "상태 코드는 필수입니다.");

        if (!ALLOWED_STATUS_ACTIONS.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 상태 코드입니다.");
        }

        return normalized;
    }

    public String normalizeStatusFilter(String statusFilter) {
        String normalized = trimToNull(statusFilter);

        if (normalized == null) {
            return "ALL";
        }

        normalized = normalized.toUpperCase(Locale.ROOT);

        if ("ALL".equals(normalized)) {
            return normalized;
        }

        if (!ADMIN_FILTERABLE_STATUSES.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 상태 필터입니다.");
        }

        return normalized;
    }

    public String normalizeAssignmentFilter(String assignmentFilter) {
        String normalized = trimToNull(assignmentFilter);

        if (normalized == null) {
            return "ALL";
        }

        normalized = normalized.toUpperCase(Locale.ROOT);

        if (!ALLOWED_ASSIGNMENT_FILTERS.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 배정 필터입니다.");
        }

        return normalized;
    }

    public String normalizeApplicationFilter(String applicationFilter) {
        String normalized = trimToNull(applicationFilter);

        if (normalized == null) {
            return "ALL";
        }

        normalized = normalized.toUpperCase(Locale.ROOT);

        if (!ALLOWED_APPLICATION_FILTERS.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 신청 필터입니다.");
        }

        return normalized;
    }

    public String normalizeApplicationReviewStatus(String applicationStatus) {
        String normalized = normalizeUpperCase(applicationStatus, "신청 상태는 필수입니다.");

        if (!ALLOWED_APPLICATION_REVIEW_STATUSES.contains(normalized)) {
            throw new SemoException.ValidationException("신청 상태는 SELECTED 또는 REJECTED만 가능합니다.");
        }

        return normalized;
    }

    public int normalizeAdminPageSize(Integer size) {
        if (size == null) {
            return DEFAULT_ADMIN_PAGE_SIZE;
        }

        if (size < 1 || size > MAX_ADMIN_PAGE_SIZE) {
            throw new SemoException.ValidationException("페이지 크기는 1~30 범위여야 합니다.");
        }

        return size;
    }

    public LocalDateTime parseDateTime(String value, String errorMessage) {
        String normalized = trimToNull(value);

        if (normalized == null) {
            return null;
        }

        try {
            return LocalDateTime.parse(normalized, REQUEST_DATE_TIME_FORMATTER);
        } catch (RuntimeException exception) {
            throw new SemoException.ValidationException(errorMessage);
        }
    }

    public void validateStatusTransition(TodoItem current, String nextStatus) {
        if (STATUS_REOPEN.equals(nextStatus)) {
            if (!TERMINAL_STATUSES.contains(current.getStatusCode())) {
                throw new SemoException.ValidationException("다시 열기는 완료되거나 취소된 업무에만 사용할 수 있습니다.");
            }

            return;
        }

        if (STATUS_OPEN.equals(nextStatus)) {
            if (TERMINAL_STATUSES.contains(current.getStatusCode())) {
                throw new SemoException.ValidationException("종료된 업무는 다시 열기로만 복구할 수 있습니다.");
            }

            return;
        }

        if (STATUS_IN_PROGRESS.equals(nextStatus)) {
            if (current.getAssignedClubProfileId() == null
                    && current.getResponsiblePositionId() == null) {
                throw new SemoException.ValidationException("담당자가 없는 업무는 진행중으로 바꿀 수 없습니다.");
            }
            if (STATUS_COMPLETED.equals(current.getStatusCode())
                    || STATUS_CANCELED.equals(current.getStatusCode())) {
                throw new SemoException.ValidationException("종료된 업무는 먼저 다시 열어야 합니다.");
            }

            return;
        }

        if (STATUS_COMPLETED.equals(nextStatus)) {
            if (current.getAssignedClubProfileId() == null
                    && current.getResponsiblePositionId() == null) {
                throw new SemoException.ValidationException("담당자가 있는 업무만 완료 처리할 수 있습니다.");
            }
            if (STATUS_CANCELED.equals(current.getStatusCode())) {
                throw new SemoException.ValidationException("취소된 업무는 먼저 다시 열어야 합니다.");
            }

            return;
        }

        if (STATUS_CANCELED.equals(nextStatus)) {
            if (STATUS_COMPLETED.equals(current.getStatusCode())) {
                throw new SemoException.ValidationException("완료된 업무는 먼저 다시 열어야 합니다.");
            }

            return;
        }

        throw new SemoException.ValidationException("지원하지 않는 상태 전이입니다.");
    }

    public String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String normalizeUpperCase(String value, String message) {
        String normalized = trimToNull(value);

        if (normalized == null) {
            throw new SemoException.ValidationException(message);
        }

        return normalized.toUpperCase(Locale.ROOT);
    }
}
