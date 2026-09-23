package semo.back.service.feature.decision.biz;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.entity.DecisionRecord;
import semo.back.service.database.pub.entity.DecisionResourceLink;
import semo.back.service.database.pub.entity.TodoItem;
import semo.back.service.database.pub.repository.DecisionFollowUpRepository;
import semo.back.service.database.pub.repository.DecisionRecordRepository;
import semo.back.service.database.pub.repository.DecisionResourceLinkRepository;
import semo.back.service.database.pub.repository.TodoItemRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class DecisionFollowUpRepositoryTest {
    private static final Long CLUB = 900001L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 9, 5, 12, 0);

    @Autowired private DecisionFollowUpRepository progress;
    @Autowired private DecisionRecordRepository records;
    @Autowired private DecisionResourceLinkRepository links;
    @Autowired private TodoItemRepository todos;

    @Test
    void findProgress_twoLinkDirections_countsEachTodoOnce() {
        Long recordId = decision(false);
        TodoItem same = todo(CLUB, recordId, "COMPLETED", NOW.minusDays(1));

        link(recordId, same.getTodoItemId());

        TodoItem snapshotOnly = todo(CLUB, null, "IN_PROGRESS", NOW.minusHours(1));

        link(recordId, snapshotOnly.getTodoItemId());
        todo(CLUB, recordId, "OPEN", NOW.plusDays(1));
        todo(CLUB, recordId, "CANCELED", NOW.minusDays(1));

        assertThat(progress.findProgress(CLUB, List.of(recordId), NOW))
                .extracting(
                        DecisionFollowUpRepository.Progress::getTotalCount,
                        DecisionFollowUpRepository.Progress::getCompletedCount,
                        DecisionFollowUpRepository.Progress::getOverdueCount)
                .containsExactly(tuple(3L, 1L, 1L));
    }

    @Test
    void findProgress_todoFromAnotherClub_doesNotCountIt() {
        Long recordId = decision(false);
        TodoItem foreign = todo(CLUB + 1, recordId, "OPEN", NOW.minusDays(1));

        link(recordId, foreign.getTodoItemId());

        assertThat(progress.findProgress(CLUB, List.of(recordId), NOW)).isEmpty();
    }

    @Test
    void findProgress_differentClubRequested_returnsNothing() {
        Long recordId = decision(false);

        todo(CLUB, recordId, "OPEN", null);

        assertThat(progress.findProgress(CLUB + 1, List.of(recordId), NOW)).isEmpty();
    }

    @Test
    void findProgress_deletedDecision_doesNotExposeProgress() {
        Long recordId = decision(true);

        todo(CLUB, recordId, "OPEN", null);

        assertThat(progress.findProgress(CLUB, List.of(recordId), NOW)).isEmpty();
    }

    @Test
    void findProgress_dueExactlyNow_isNotOverdue() {
        Long recordId = decision(false);

        todo(CLUB, recordId, "OPEN", NOW);

        assertThat(progress.findProgress(CLUB, List.of(recordId), NOW))
                .extracting(DecisionFollowUpRepository.Progress::getOverdueCount)
                .containsExactly(0L);
    }

    private Long decision(boolean deleted) {
        return records.saveAndFlush(
                        DecisionRecord.builder()
                                .clubId(CLUB)
                                .recordType("DECISION")
                                .statusCode("CONFIRMED")
                                .visibilityScope("MEMBERS")
                                .title("결정")
                                .decisionContent("변경하지 않는 결정 내용")
                                .createdByClubProfileId(1L)
                                .deleted(deleted)
                                .build())
                .getDecisionRecordId();
    }

    private TodoItem todo(Long clubId, Long recordId, String status, LocalDateTime dueAt) {
        return todos.saveAndFlush(
                TodoItem.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(1L)
                        .todoType("OPERATIONS")
                        .assignmentMode("DIRECT_ASSIGN")
                        .statusCode(status)
                        .title("후속 업무")
                        .dueAt(dueAt)
                        .linkedDecisionRecordId(recordId)
                        .build());
    }

    private void link(Long recordId, Long todoId) {
        links.saveAndFlush(
                DecisionResourceLink.builder()
                        .decisionRecordId(recordId)
                        .relationType("FOLLOW_UP")
                        .resourceType("TODO_ITEM")
                        .resourceId(todoId)
                        .resourceTitleSnapshot("확정 당시 업무")
                        .resourcePathSnapshot("/clubs/" + CLUB + "/more/todos")
                        .build());
    }
}
