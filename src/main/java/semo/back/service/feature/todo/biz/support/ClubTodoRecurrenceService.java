package semo.back.service.feature.todo.biz.support;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.TodoChecklistItem;
import semo.back.service.database.pub.entity.TodoItem;
import semo.back.service.database.pub.entity.TodoItemAssignee;
import semo.back.service.database.pub.repository.TodoChecklistItemRepository;
import semo.back.service.database.pub.repository.TodoItemAssigneeRepository;
import semo.back.service.database.pub.repository.TodoItemRepository;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ClubTodoRecurrenceService {
    private static final String ASSIGNMENT_MODE_DIRECT_ASSIGN = "DIRECT_ASSIGN";
    private static final String STATUS_OPEN = "OPEN";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final String RECURRENCE_NONE = "NONE";
    private static final String RECURRENCE_WEEKLY = "WEEKLY";
    private static final String RECURRENCE_MONTHLY = "MONTHLY";

    private final TodoItemRepository todoItemRepository;
    private final TodoItemAssigneeRepository todoItemAssigneeRepository;
    private final TodoChecklistItemRepository todoChecklistItemRepository;
    private final ClubNotificationPublisher clubNotificationPublisher;
    private final semo.back.service.database.pub.repository.ClubMemberPositionRepository positions;
    private final semo.back.service.database.pub.repository.ClubProfileRepository profiles;

    public String normalizeMode(String value) {
        if (value == null || value.isBlank()) {
            return "AFTER_COMPLETION";
        }

        if (!List.of("AFTER_COMPLETION", "CALENDAR").contains(value)) {
            throw new SemoException.ValidationException("반복 생성 방식을 확인해주세요.");
        }

        return value;
    }

    /**
     * 반복 설정 변경에 맞춰 기준 일자와 다음 생성 시각을 갱신한다.
     *
     * 처리 규칙: 이미 다음 회차가 있으면 이전 회차의 반복 설정 변경을 거절하고 날짜 기준 반복의 마지막 회차에만 다음 생성 시각을 둔다.
     */
    public void configure(
            TodoItem next, TodoItem previous, LocalDateTime dueAt, LocalDateTime workStartAt) {
        boolean changed =
                previous == null
                        || hasConfigurationChanged(
                                previous,
                                next.getRecurrenceFrequency(),
                                next.getRecurrenceInterval(),
                                next.getRecurrenceEndDate())
                        || !normalizeMode(previous.getRecurrenceMode())
                                .equals(normalizeMode(next.getRecurrenceMode()))
                        || !Objects.equals(previous.getDueAt(), dueAt)
                        || !Objects.equals(previous.getWorkStartAt(), workStartAt)
                        || !Objects.equals(previous.getWorkEndAt(), next.getWorkEndAt());
        boolean hasChild =
                previous != null
                        && todoItemRepository
                                .findByRecurrenceSourceTodoItemId(previous.getTodoItemId())
                                .isPresent();

        if (changed && hasChild) {
            throw new SemoException.ValidationException(
                    "다음 회차가 이미 생성되었습니다. 가장 최근 회차에서 반복 설정을 변경해주세요.");
        }

        LocalDate anchor = recurrenceAnchorDate(dueAt, workStartAt);

        next.anchorRecurrence(
                changed || previous.getRecurrenceAnchorDay() == null
                        ? (anchor == null ? null : anchor.getDayOfMonth())
                        : previous.getRecurrenceAnchorDay());
        next.scheduleNextOccurrence(
                !hasChild
                                && "CALENDAR".equals(next.getRecurrenceMode())
                                && !RECURRENCE_NONE.equals(next.getRecurrenceFrequency())
                        ? nextCalendarDate(next)
                        : null);
    }

    /**
     * 날짜 기준 반복 업무의 다음 생성일 자정을 계산한다.
     *
     * 처리 규칙: 매월 반복은 최초 기준 일을 유지하되 짧은 달에서는 말일로 제한하고 반복 종료일을 넘으면 다음 시각을 반환하지 않는다.
     */
    public LocalDateTime nextCalendarDate(TodoItem item) {
        LocalDate anchor = recurrenceAnchorDate(item.getDueAt(), item.getWorkStartAt());

        if (anchor == null || RECURRENCE_NONE.equals(normalizedRecurrenceFrequency(item))) {
            return null;
        }

        LocalDate next =
                RECURRENCE_WEEKLY.equals(item.getRecurrenceFrequency())
                        ? anchor.plusWeeks(normalizedRecurrenceInterval(item))
                        : anchor.plusMonths(normalizedRecurrenceInterval(item));

        if (RECURRENCE_MONTHLY.equals(item.getRecurrenceFrequency())) {
            next =
                    next.withDayOfMonth(
                            Math.min(
                                    item.getRecurrenceAnchorDay() == null
                                            ? anchor.getDayOfMonth()
                                            : item.getRecurrenceAnchorDay(),
                                    next.lengthOfMonth()));
        }

        return item.getRecurrenceEndDate() != null && next.isAfter(item.getRecurrenceEndDate())
                ? null
                : next.atStartOfDay();
    }

    public void validateRecurrence(
            String recurrenceFrequency,
            LocalDate recurrenceEndDate,
            LocalDateTime dueAt,
            LocalDateTime workStartAt) {
        if (RECURRENCE_NONE.equals(recurrenceFrequency)) {
            if (recurrenceEndDate != null) {
                throw new SemoException.ValidationException("반복 종료일을 사용하려면 반복 주기를 선택해야 합니다.");
            }

            return;
        }

        LocalDate anchorDate = recurrenceAnchorDate(dueAt, workStartAt);

        if (anchorDate == null) {
            throw new SemoException.ValidationException("반복 업무는 마감일 또는 업무 시작 시간이 필요합니다.");
        }
        if (recurrenceEndDate != null && recurrenceEndDate.isBefore(anchorDate)) {
            throw new SemoException.ValidationException("반복 종료일은 첫 업무 기준일보다 빠를 수 없습니다.");
        }
    }

    public boolean hasConfigurationChanged(
            TodoItem current,
            String recurrenceFrequency,
            int recurrenceInterval,
            LocalDate recurrenceEndDate) {
        return !normalizedRecurrenceFrequency(current).equals(recurrenceFrequency)
                || normalizedRecurrenceInterval(current) != recurrenceInterval
                || !Objects.equals(current.getRecurrenceEndDate(), recurrenceEndDate);
    }

    /**
     * 완료 후 생성 방식의 업무가 끝났을 때 다음 회차를 만든다.
     *
     * 처리 규칙: 완료 상태와 반복 주기를 검사하며 CALENDAR 방식은 완료 처리에서 새 회차를 생성하지 않는다.
     *
     * 주의: 기존 업무 변경과 같은 트랜잭션에서 호출해야 한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.MANDATORY)
    public TodoItem createNextTodo(TodoItem completed, Long actorClubProfileId) {
        String recurrenceFrequency = normalizedRecurrenceFrequency(completed);

        if ("CALENDAR".equals(completed.getRecurrenceMode())
                || !STATUS_COMPLETED.equals(completed.getStatusCode())
                || RECURRENCE_NONE.equals(recurrenceFrequency)) {
            return null;
        }

        return createOccurrence(completed, actorClubProfileId, false);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.MANDATORY)
    public TodoItem createCalendarOccurrence(TodoItem current) {
        return createOccurrence(current, current.getCreatedByClubProfileId(), true);
    }

    /**
     * 이전 회차를 연결한 새 업무와 담당·체크리스트를 생성한다.
     *
     * 처리 규칙: 같은 원본의 다음 회차가 이미 있으면 재사용하고, 직책 담당은 유지하면서 일정 링크와 체크리스트 완료 상태는 새 회차에 이월하지 않는다.
     *
     * 주의: 날짜 기준 반복에서는 비활성 개인 담당자를 제외하고 다음 생성 시각을 새 회차로 넘긴다.
     */
    private TodoItem createOccurrence(
            TodoItem completed, Long actorClubProfileId, boolean calendar) {
        String recurrenceFrequency = normalizedRecurrenceFrequency(completed);
        TodoItem existing =
                todoItemRepository
                        .findByRecurrenceSourceTodoItemId(completed.getTodoItemId())
                        .orElse(null);

        // 재시도는 이미 생성된 자식 회차를 반환해 담당자와 체크리스트의 중복 생성을 막는다.
        if (existing != null) {
            return existing;
        }

        int recurrenceInterval = normalizedRecurrenceInterval(completed);
        LocalDateTime nextDueAt =
                shiftDateTime(completed.getDueAt(), recurrenceFrequency, recurrenceInterval);
        LocalDateTime nextWorkStartAt =
                shiftDateTime(completed.getWorkStartAt(), recurrenceFrequency, recurrenceInterval);
        LocalDateTime nextWorkEndAt =
                shiftDateTime(completed.getWorkEndAt(), recurrenceFrequency, recurrenceInterval);
        LocalDate nextAnchorDate = recurrenceAnchorDate(nextDueAt, nextWorkStartAt);

        if (nextAnchorDate == null
                || completed.getRecurrenceEndDate() != null
                        && nextAnchorDate.isAfter(completed.getRecurrenceEndDate())) {
            return null;
        }

        if (calendar) {
            LocalDateTime occurrence = nextCalendarDate(completed);

            if (occurrence == null) {
                completed.scheduleNextOccurrence(null);

                return null;
            }

            long days =
                    java.time.temporal.ChronoUnit.DAYS.between(
                            recurrenceAnchorDate(completed.getDueAt(), completed.getWorkStartAt()),
                            occurrence.toLocalDate());

            nextDueAt = completed.getDueAt() == null ? null : completed.getDueAt().plusDays(days);
            nextWorkStartAt =
                    completed.getWorkStartAt() == null
                            ? null
                            : completed.getWorkStartAt().plusDays(days);
            nextWorkEndAt =
                    completed.getWorkEndAt() == null
                            ? null
                            : completed.getWorkEndAt().plusDays(days);
        }

        List<TodoItemAssignee> currentAssignees =
                todoItemAssigneeRepository.findByTodoItemIdOrderByTodoItemAssigneeIdAsc(
                        completed.getTodoItemId());
        List<Long> nextAssigneeIds =
                completed.getResponsiblePositionId() == null
                                && ASSIGNMENT_MODE_DIRECT_ASSIGN.equals(
                                        completed.getAssignmentMode())
                        ? resolveAssigneeIds(completed, currentAssignees)
                        : List.of();

        if (calendar && !nextAssigneeIds.isEmpty()) {
            var active =
                    profiles.findMemberDisplays(completed.getClubId(), nextAssigneeIds).stream()
                            .filter(row -> row.active())
                            .map(row -> row.clubProfileId())
                            .collect(java.util.stream.Collectors.toSet());

            nextAssigneeIds = nextAssigneeIds.stream().filter(active::contains).toList();
        }

        Long primaryAssigneeId = nextAssigneeIds.isEmpty() ? null : nextAssigneeIds.getFirst();
        TodoItem next =
                todoItemRepository.save(
                        TodoItem.builder()
                                .clubId(completed.getClubId())
                                .responsiblePositionId(completed.getResponsiblePositionId())
                                .responsiblePositionName(completed.getResponsiblePositionName())
                                .createdByClubProfileId(completed.getCreatedByClubProfileId())
                                .assignedClubProfileId(primaryAssigneeId)
                                .assignedByClubProfileId(
                                        primaryAssigneeId == null ? null : actorClubProfileId)
                                .todoType(completed.getTodoType())
                                .assignmentMode(completed.getAssignmentMode())
                                .statusCode(STATUS_OPEN)
                                .priorityCode(completed.getPriorityCode())
                                .recruitmentCapacity(completed.getRecruitmentCapacity())
                                .title(completed.getTitle())
                                .description(completed.getDescription())
                                .dueAt(nextDueAt)
                                .workStartAt(nextWorkStartAt)
                                .workEndAt(nextWorkEndAt)
                                .linkedScheduleEventId(null)
                                .linkedDecisionRecordId(completed.getLinkedDecisionRecordId())
                                .recurrenceMode(normalizeMode(completed.getRecurrenceMode()))
                                .recurrenceAnchorDay(completed.getRecurrenceAnchorDay())
                                .recurrenceFrequency(recurrenceFrequency)
                                .recurrenceInterval(recurrenceInterval)
                                .recurrenceEndDate(completed.getRecurrenceEndDate())
                                .recurrenceSourceTodoItemId(completed.getTodoItemId())
                                .completedByClubProfileId(null)
                                .completedAt(null)
                                .build());

        if (calendar) {
            completed.scheduleNextOccurrence(null);
            next.scheduleNextOccurrence(nextCalendarDate(next));
        }

        replaceAssignees(next.getTodoItemId(), nextAssigneeIds, actorClubProfileId);
        cloneChecklist(completed.getTodoItemId(), next.getTodoItemId());

        notifyAssignees(
                next,
                next.getResponsiblePositionId() == null
                        ? nextAssigneeIds
                        : positions.findActiveProfileIds(
                                next.getClubId(), next.getResponsiblePositionId()));

        return next;
    }

    private List<Long> resolveAssigneeIds(TodoItem todoItem, List<TodoItemAssignee> assignees) {
        List<Long> ids =
                assignees.stream().map(TodoItemAssignee::getClubProfileId).distinct().toList();

        if (!ids.isEmpty()) {
            return ids;
        }

        return todoItem.getAssignedClubProfileId() == null
                ? List.of()
                : List.of(todoItem.getAssignedClubProfileId());
    }

    private void replaceAssignees(
            Long todoItemId, List<Long> assigneeIds, Long actorClubProfileId) {
        todoItemAssigneeRepository.deleteByTodoItemId(todoItemId);
        todoItemAssigneeRepository.flush();

        if (assigneeIds.isEmpty()) {
            return;
        }

        todoItemAssigneeRepository.saveAll(
                assigneeIds.stream()
                        .map(
                                profileId ->
                                        TodoItemAssignee.builder()
                                                .todoItemId(todoItemId)
                                                .clubProfileId(profileId)
                                                .assignedByClubProfileId(actorClubProfileId)
                                                .build())
                        .toList());
    }

    /**
     * 반복 업무의 체크리스트 구성을 새 회차에 복사한다.
     *
     * 처리 규칙: 내용과 순서는 유지하되 완료 여부·완료자·완료 시각은 초기화하여 이전 회차의 수행 결과와 분리한다.
     */
    private void cloneChecklist(Long sourceTodoItemId, Long nextTodoItemId) {
        List<TodoChecklistItem> sourceItems =
                todoChecklistItemRepository
                        .findByTodoItemIdOrderBySortOrderAscTodoChecklistItemIdAsc(
                                sourceTodoItemId);

        if (sourceItems.isEmpty()) {
            return;
        }

        todoChecklistItemRepository.saveAll(
                sourceItems.stream()
                        .map(
                                item ->
                                        TodoChecklistItem.builder()
                                                .todoItemId(nextTodoItemId)
                                                .content(item.getContent())
                                                .sortOrder(item.getSortOrder())
                                                .completed(false)
                                                .completedByClubProfileId(null)
                                                .completedAt(null)
                                                .build())
                        .toList());
    }

    private void notifyAssignees(TodoItem todoItem, List<Long> assigneeIds) {
        assigneeIds.forEach(
                assigneeId ->
                        clubNotificationPublisher.notifyClubProfile(
                                assigneeId,
                                new NotificationCommand(
                                        todoItem.getClubId(),
                                        "TODO_RECURRING_CREATED",
                                        "다음 반복 업무가 열렸습니다",
                                        "'" + todoItem.getTitle() + "' 다음 회차 업무를 확인해주세요.",
                                        "TODO_ITEM",
                                        todoItem.getTodoItemId(),
                                        "/clubs/" + todoItem.getClubId() + "/more/todos",
                                        "todo-recurring:" + todoItem.getTodoItemId())));
    }

    private LocalDate recurrenceAnchorDate(LocalDateTime dueAt, LocalDateTime workStartAt) {
        if (workStartAt != null) {
            return workStartAt.toLocalDate();
        }

        return dueAt == null ? null : dueAt.toLocalDate();
    }

    private LocalDateTime shiftDateTime(
            LocalDateTime value, String recurrenceFrequency, int recurrenceInterval) {
        if (value == null) {
            return null;
        }

        return switch (recurrenceFrequency) {
            case RECURRENCE_WEEKLY -> value.plusWeeks(recurrenceInterval);
            case RECURRENCE_MONTHLY -> value.plusMonths(recurrenceInterval);
            default -> value;
        };
    }

    private String normalizedRecurrenceFrequency(TodoItem todoItem) {
        return todoItem.getRecurrenceFrequency() == null
                        || todoItem.getRecurrenceFrequency().isBlank()
                ? RECURRENCE_NONE
                : todoItem.getRecurrenceFrequency();
    }

    private int normalizedRecurrenceInterval(TodoItem todoItem) {
        return todoItem.getRecurrenceInterval() == null
                ? 1
                : Math.max(1, todoItem.getRecurrenceInterval());
    }
}
