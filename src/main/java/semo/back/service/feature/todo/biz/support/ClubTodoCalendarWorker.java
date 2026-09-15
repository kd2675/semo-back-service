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

    @Scheduled(initialDelayString = "${semo.todo.recurrence.initial-delay-ms:60000}", fixedDelayString = "${semo.todo.recurrence.poll-ms:60000}")
    public void generateDue() {
        var now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        for (var todo : todos.findCalendarDue(now, PageRequest.of(0, 50))) {
            try { service.generate(todo.getClubId(), todo.getTodoItemId(), now); }
            catch (RuntimeException error) { log.error("Calendar todo generation failed: clubId={}, todoId={}", todo.getClubId(), todo.getTodoItemId(), error); }
        }
    }
}
