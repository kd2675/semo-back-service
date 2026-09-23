package semo.back.service.feature.todo.biz.support;

import java.time.LocalDateTime;
import java.time.ZoneId;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import semo.back.service.database.pub.repository.TodoItemRepository;

@Component
@Profile("!test")
@RequiredArgsConstructor
@Slf4j
public class ClubTodoCalendarWorker {
    private final TodoItemRepository todos;
    private final ClubTodoCalendarService service;

    /**
     * 한국 시간 기준 생성 예정 시각이 지난 반복 업무를 찾아 생성 서비스에 넘긴다.
     *
     * 처리 규칙: 한 번에 최대 50개 원본을 조회하고 각 원본의 잠금·회차 보충은 서비스에 위임하며 한 건 실패로 나머지를 중단하지 않는다.
     */
    @Scheduled(
            initialDelayString = "${semo.todo.recurrence.initial-delay-ms:60000}",
            fixedDelayString = "${semo.todo.recurrence.poll-ms:60000}")
    public void generateDue() {
        var now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));

        for (var todo : todos.findCalendarDue(now, PageRequest.of(0, 50))) {
            try {
                service.generate(todo.getClubId(), todo.getTodoItemId(), now);
            } catch (RuntimeException error) {
                log.error(
                        "Calendar todo generation failed: clubId={}, todoId={}",
                        todo.getClubId(),
                        todo.getTodoItemId(),
                        error);
            }
        }
    }
}
