package semo.back.service.feature.contentops.biz;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.entity.ClubScheduleEvent;
import semo.back.service.database.pub.entity.ClubEventParticipant;
import semo.back.service.database.pub.entity.ClubNotice;
import semo.back.service.database.pub.repository.ClubContentOperationsRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.database.pub.repository.ClubNoticeRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:content_ops_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:content_ops_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.master.driver-class-name=org.h2.Driver",
            "database.datasource.pub.slave1.driver-class-name=org.h2.Driver"
        })
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class ClubContentOperationsRepositoryTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 9, 14, 12, 0);

    @Autowired private ClubContentOperationsRepository repository;
    @Autowired private ClubScheduleEventRepository events;
    @Autowired private ClubEventParticipantRepository participants;
    @Autowired private ClubNoticeRepository notices;

    @Test
    void flags_nativeQuery_returnsNumericFlagsForAllBooleanColumns() {
        event(900001L, "일정", NOW, true, "SCHEDULED");

        var row = query(false, true, "ALL", "%", 21, 0).getFirst();

        assertThat(
                        List.of(
                                row.getPinned().intValue(),
                                row.getSharedBoard().intValue(),
                                row.getSharedCalendar().intValue(),
                                row.getParticipationEnabled().intValue()))
                .containsExactly(0, 1, 0, 1);
    }

    @Test
    void pending_oldUnsharedEvent_isVisibleWithExactParticipantCount() {
        var event = event(900001L, "이전 일정", NOW.minusMonths(6), false, "SCHEDULED");

        participant(event, 1L, "GOING", null);
        participant(event, 2L, "GOING", "PRESENT");
        participant(event, 3L, "NOT_GOING", null);

        assertThat(query(false, true, "PENDING", "%", 21, 0))
                .extracting(
                        ClubContentOperationsRepository.Row::getTitle,
                        ClubContentOperationsRepository.Row::getPendingCount)
                .containsExactly(tuple("이전 일정", 1L));
    }

    @Test
    void pending_canceledFutureAndForeignEvents_areExcluded() {
        participant(event(900001L, "취소", NOW.minusDays(1), true, "CANCELLED"), 1L, "GOING", null);
        participant(event(900001L, "예정", NOW.plusDays(1), true, "SCHEDULED"), 1L, "GOING", null);
        participant(
                event(900002L, "다른 모임", NOW.minusDays(1), true, "SCHEDULED"), 1L, "GOING", null);

        assertThat(query(false, true, "PENDING", "%", 21, 0)).isEmpty();
    }

    @Test
    void board_unsharedSchedule_isNotPublishedBoardContent() {
        event(900001L, "미공유", NOW, false, "SCHEDULED");
        event(900001L, "공유", NOW, true, "SCHEDULED");

        assertThat(query(true, true, "ALL", "%", 21, 0))
                .extracting(ClubContentOperationsRepository.Row::getTitle)
                .containsExactly("공유");
    }

    @Test
    void board_unsharedFilter_includesUnpublishedScheduleForManagement() {
        event(900001L, "미공유", NOW, false, "SCHEDULED");
        event(900001L, "공유", NOW, true, "SCHEDULED");

        assertThat(query(true, true, "UNSHARED", "%", 21, 0))
                .extracting(ClubContentOperationsRepository.Row::getTitle)
                .containsExactly("미공유");
    }

    @Test
    void pagination_equalDates_haveStableNonOverlappingPages() {
        event(900001L, "첫 일정", NOW, true, "SCHEDULED");
        event(900001L, "둘째 일정", NOW, true, "SCHEDULED");

        assertThat(
                        List.of(
                                query(false, true, "ALL", "%", 1, 0).getFirst().getTitle(),
                                query(false, true, "ALL", "%", 1, 1).getFirst().getTitle()))
                .containsExactly("둘째 일정", "첫 일정");
    }

    @Test
    void pending_withoutAttendancePermission_doesNotExposeCounts() {
        participant(event(900001L, "일정", NOW, true, "SCHEDULED"), 1L, "GOING", null);

        assertThat(query(false, false, "ALL", "%", 21, 0))
                .extracting(ClubContentOperationsRepository.Row::getPendingCount)
                .containsExactly(0L);
    }

    @Test
    void notices_directAndLinkedRecords_excludesDuplicatesAndDeleted() {
        var direct = notice("직접 공지", false);

        notice("삭제 공지", true);

        var linked = notice("연결된 공지", false);

        events.saveAndFlush(
                ClubScheduleEvent.builder()
                        .clubId(900001L)
                        .authorClubProfileId(1L)
                        .title("연결 일정")
                        .startAt(NOW)
                        .categoryKey("GENERAL")
                        .eventStatus("SCHEDULED")
                        .visibilityStatus("MEMBERS")
                        .linkedNoticeId(linked.getNoticeId())
                        .sharedToBoard(true)
                        .build());

        assertThat(
                        repository.findContent(
                                900001L, true, true, false, false, false, false, "ALL", "ALL", "%",
                                NOW, 21, 0))
                .extracting(ClubContentOperationsRepository.Row::getId)
                .containsExactly(direct.getNoticeId());
    }

    private List<ClubContentOperationsRepository.Row> query(
            boolean board,
            boolean attendance,
            String filter,
            String keyword,
            int size,
            int offset) {
        return repository.findContent(
                900001L,
                board,
                false,
                true,
                false,
                false,
                attendance,
                "ALL",
                filter,
                keyword,
                NOW,
                size,
                offset);
    }

    private ClubScheduleEvent event(
            Long clubId, String title, LocalDateTime start, boolean shared, String status) {
        return events.saveAndFlush(
                ClubScheduleEvent.builder()
                        .clubId(clubId)
                        .authorClubProfileId(1L)
                        .title(title)
                        .startAt(start)
                        .categoryKey("GENERAL")
                        .eventStatus(status)
                        .visibilityStatus("MEMBERS")
                        .sharedToBoard(shared)
                        .participationEnabled(true)
                        .build());
    }

    private void participant(
            ClubScheduleEvent event, Long profileId, String participation, String attendance) {
        participants.saveAndFlush(
                ClubEventParticipant.builder()
                        .eventId(event.getEventId())
                        .clubProfileId(profileId)
                        .participationStatus(participation)
                        .attendanceStatus(attendance)
                        .build());
    }

    private ClubNotice notice(String title, boolean deleted) {
        return notices.saveAndFlush(
                ClubNotice.builder()
                        .clubId(900001L)
                        .authorClubProfileId(1L)
                        .title(title)
                        .content("본문")
                        .publishedAt(NOW)
                        .deleted(deleted)
                        .build());
    }
}
