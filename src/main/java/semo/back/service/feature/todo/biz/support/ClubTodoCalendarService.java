package semo.back.service.feature.todo.biz.support;

import java.time.LocalDateTime;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.repository.ClubFeatureRepository;
import semo.back.service.database.pub.repository.TodoItemRepository;
import semo.back.service.feature.position.biz.PositionActivityRecorder;

@Service
@RequiredArgsConstructor
public class ClubTodoCalendarService {
    private final TodoItemRepository todos;
    private final ClubFeatureRepository features;
    private final ClubTodoRecurrenceService recurrence;
    private final PositionActivityRecorder activity;

    /**
     * 생성 시각이 지난 날짜 기준 반복 업무를 누락 회차까지 보충한다.
     *
     * 처리 규칙: 원본 업무를 잠그고 기능 활성 여부를 확인하며, 이전 업무의 완료 여부와 무관하게 한 번에 최대 24회차를 생성한다.
     *
     * 주의: 취소된 회차는 이어 만들지 않으며 직책 업무의 자동 생성도 직책 활동에 기록한다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public int generate(Long clubId, Long todoId, LocalDateTime now) {
        var current = todos.findForUpdate(todoId, clubId).orElse(null);

        if (current == null
                || !features.findByClubIdAndFeatureKey(clubId, "TODO")
                        .map(f -> f.isEnabled())
                        .orElse(false)) {
            return 0;
        }

        int count = 0;

        while (count < 24
                && "CALENDAR".equals(current.getRecurrenceMode())
                && !"NONE".equals(current.getRecurrenceFrequency())
                && !"CANCELED".equals(current.getStatusCode())
                && current.getNextOccurrenceAt() != null
                && !current.getNextOccurrenceAt().isAfter(now)) {
            var next = recurrence.createCalendarOccurrence(current);

            current.scheduleNextOccurrence(null);

            if (next == null) {
                break;
            }

            if (next.getResponsiblePositionId() != null) {
                activity.append(
                        clubId,
                        next.getResponsiblePositionId(),
                        null,
                        null,
                        "자동 생성",
                        next.getResponsiblePositionName(),
                        "TODO",
                        "CALENDAR_CREATED",
                        "할 일",
                        "날짜 기준 반복 업무 '" + next.getTitle() + "'가 생성되었습니다.",
                        next.getTodoItemId(),
                        now);
            }

            current = next;
            count++;
        }

        return count;
    }
}
