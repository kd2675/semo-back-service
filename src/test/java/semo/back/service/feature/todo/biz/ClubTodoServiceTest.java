package semo.back.service.feature.todo.biz;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.ClubMemberPosition;
import semo.back.service.database.pub.entity.ClubPosition;
import semo.back.service.database.pub.entity.ClubPositionPermission;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.DecisionRecord;
import semo.back.service.database.pub.entity.TodoItem;
import semo.back.service.database.pub.repository.ClubMemberPositionRepository;
import semo.back.service.database.pub.repository.ClubFeatureRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubPositionPermissionRepository;
import semo.back.service.database.pub.repository.ClubPositionRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.DecisionRecordRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.database.pub.repository.TodoItemApplicationRepository;
import semo.back.service.database.pub.repository.TodoChecklistItemRepository;
import semo.back.service.database.pub.repository.TodoCommentRepository;
import semo.back.service.database.pub.repository.TodoItemAssigneeRepository;
import semo.back.service.database.pub.repository.TodoItemRepository;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.profile.biz.ProfileUserService;
import semo.back.service.feature.todo.vo.CreateClubTodoRequest;
import semo.back.service.feature.todo.vo.AdminTodoFilters;
import semo.back.service.feature.todo.vo.TodoSummaryResponse;
import semo.back.service.feature.todo.vo.CreateTodoChecklistItemRequest;
import semo.back.service.feature.todo.vo.CreateTodoCommentRequest;
import semo.back.service.feature.todo.vo.CreateTodoApplicationRequest;
import semo.back.service.feature.todo.vo.ReviewTodoItemApplicationRequest;
import semo.back.service.feature.todo.vo.UpdateClubTodoRequest;
import semo.back.service.feature.todo.vo.UpdateTodoChecklistItemRequest;
import semo.back.service.feature.todo.vo.UpdateTodoStatusRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
class ClubTodoServiceTest {

    @Autowired private ClubTodoService clubTodoService;

    @Autowired private ClubTodoCollaborationService clubTodoCollaborationService;

    @Autowired private ClubService clubService;

    @Autowired private ClubFeatureService clubFeatureService;

    @Autowired private ProfileUserService profileUserService;

    @Autowired private TodoItemRepository todoItemRepository;

    @Autowired private TodoItemApplicationRepository todoItemApplicationRepository;

    @Autowired private TodoItemAssigneeRepository todoItemAssigneeRepository;

    @Autowired private TodoChecklistItemRepository todoChecklistItemRepository;

    @Autowired private TodoCommentRepository todoCommentRepository;

    @Autowired private DecisionRecordRepository decisionRecordRepository;

    @Autowired private ClubFeatureRepository clubFeatureRepository;

    @Autowired private ClubProfileRepository clubProfileRepository;

    @Autowired private ClubMemberPositionRepository clubMemberPositionRepository;

    @Autowired private ClubPositionPermissionRepository clubPositionPermissionRepository;

    @Autowired private ClubPositionRepository clubPositionRepository;

    @Autowired private ClubMemberRepository clubMemberRepository;

    @Autowired private ClubRepository clubRepository;

    @Autowired private ProfileUserRepository profileUserRepository;

    @Autowired private FeatureCatalogRepository featureCatalogRepository;

    @Autowired
    private semo.back.service.feature.todo.biz.support.ClubTodoCalendarService calendarService;

    private record CalendarFixture(Long clubId, Long todoId) {}

    private CalendarFixture calendarTodo(String dueAt, String endDate) {
        Long clubId = createEnabledClub("calendar-owner", "운영자", "반복 업무 모임");
        Long assignee = addActiveMember(clubId, "calendar-member", "담당자");
        var todo =
                clubTodoService.createTodo(
                        clubId,
                        "calendar-owner",
                        new CreateClubTodoRequest(
                                "월간 확인",
                                "회차별 처리",
                                "OPERATIONS",
                                "DIRECT_ASSIGN",
                                assignee,
                                dueAt,
                                null,
                                "NORMAL",
                                1,
                                null,
                                null,
                                null,
                                null,
                                "MONTHLY",
                                1,
                                endDate,
                                null,
                                "CALENDAR"));

        return new CalendarFixture(clubId, todo.todoItemId());
    }

    @Test
    void calendar_unfinishedPrevious_generatesNewOpenOccurrence() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        calendarService.generate(
                f.clubId(), f.todoId(), LocalDateTime.parse("2026-09-15T00:00:00"));

        var next = todoItemRepository.findByRecurrenceSourceTodoItemId(f.todoId()).orElseThrow();

        assertThat(
                        List.of(
                                todoItemRepository
                                        .findById(f.todoId())
                                        .orElseThrow()
                                        .getStatusCode(),
                                next.getStatusCode(),
                                next.getDueAt()))
                .containsExactly("OPEN", "OPEN", LocalDateTime.parse("2026-09-15T18:00:00"));
    }

    @Test
    void calendar_beforeScheduledDay_doesNotGenerateEarly() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        assertThat(
                        calendarService.generate(
                                f.clubId(), f.todoId(), LocalDateTime.parse("2026-09-14T23:59:59")))
                .isZero();
    }

    @Test
    void calendar_earlyCompletion_keepsScheduledGeneration() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        clubTodoService.completeTodo(f.clubId(), f.todoId(), "calendar-member");

        assertThat(todoItemRepository.findByRecurrenceSourceTodoItemId(f.todoId())).isEmpty();
    }

    @Test
    void calendar_completedPrevious_stillGeneratesOnDate() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        clubTodoService.completeTodo(f.clubId(), f.todoId(), "calendar-member");

        assertThat(
                        calendarService.generate(
                                f.clubId(), f.todoId(), LocalDateTime.parse("2026-09-15T00:00:00")))
                .isEqualTo(1);
    }

    @Test
    void calendar_monthEnd_returnsToOriginalDayAfterFebruary() {
        var f = calendarTodo("2026-01-31T18:00:00", null);

        calendarService.generate(
                f.clubId(), f.todoId(), LocalDateTime.parse("2026-03-30T00:00:00"));

        var feb = todoItemRepository.findByRecurrenceSourceTodoItemId(f.todoId()).orElseThrow();

        calendarService.generate(
                f.clubId(), feb.getTodoItemId(), LocalDateTime.parse("2026-03-31T00:00:00"));

        var march =
                todoItemRepository
                        .findByRecurrenceSourceTodoItemId(feb.getTodoItemId())
                        .orElseThrow();

        assertThat(List.of(feb.getDueAt(), march.getDueAt()))
                .containsExactly(
                        LocalDateTime.parse("2026-02-28T18:00:00"),
                        LocalDateTime.parse("2026-03-31T18:00:00"));
    }

    @Test
    void calendar_afterDowntime_generatesMissedOccurrencesWithoutFinishingOldOnes() {
        var f = calendarTodo("2026-01-15T18:00:00", null);

        assertThat(
                        calendarService.generate(
                                f.clubId(), f.todoId(), LocalDateTime.parse("2026-04-15T00:00:00")))
                .isEqualTo(3);
    }

    @Test
    void calendar_endDate_preventsFollowingOccurrence() {
        var f = calendarTodo("2026-08-15T18:00:00", "2026-09-14");

        assertThat(
                        calendarService.generate(
                                f.clubId(), f.todoId(), LocalDateTime.parse("2026-10-15T00:00:00")))
                .isZero();
    }

    @Test
    void calendar_sameSourceRetried_isIdempotent() {
        var f = calendarTodo("2026-08-15T18:00:00", null);
        var now = LocalDateTime.parse("2026-09-15T00:00:00");

        calendarService.generate(f.clubId(), f.todoId(), now);

        assertThat(calendarService.generate(f.clubId(), f.todoId(), now)).isZero();
    }

    @Test
    void calendar_twoWorkers_createOneOccurrence() throws Exception {
        var f = calendarTodo("2026-08-15T18:00:00", null);
        var now = LocalDateTime.parse("2026-09-15T00:00:00");
        var gate = new java.util.concurrent.CountDownLatch(1);

        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first =
                    executor.submit(
                            () -> {
                                gate.await();

                                return calendarService.generate(f.clubId(), f.todoId(), now);
                            });
            var second =
                    executor.submit(
                            () -> {
                                gate.await();

                                return calendarService.generate(f.clubId(), f.todoId(), now);
                            });

            gate.countDown();

            assertThat(
                            first.get(20, java.util.concurrent.TimeUnit.SECONDS)
                                    + second.get(20, java.util.concurrent.TimeUnit.SECONDS))
                    .isEqualTo(1);
        }
    }

    @Test
    void calendar_stopCompletedSource_preservesCompletionAndPreventsGeneration() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        clubTodoService.completeTodo(f.clubId(), f.todoId(), "calendar-member");
        clubTodoService.stopRecurrence(f.clubId(), f.todoId(), "calendar-owner");

        assertThat(
                        List.of(
                                todoItemRepository
                                        .findById(f.todoId())
                                        .orElseThrow()
                                        .getStatusCode(),
                                calendarService.generate(
                                        f.clubId(),
                                        f.todoId(),
                                        LocalDateTime.parse("2026-09-15T00:00:00"))))
                .containsExactly("COMPLETED", 0);
    }

    @Test
    void calendar_memberCannotStopSchedule_requiresManagementPermission() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        assertThatThrownBy(
                        () ->
                                clubTodoService.stopRecurrence(
                                        f.clubId(), f.todoId(), "calendar-member"))
                .hasMessageContaining("권한");
    }

    @Test
    void calendar_canceledSource_doesNotGenerate() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        clubTodoService.updateTodoStatus(
                f.clubId(), f.todoId(), "calendar-owner", new UpdateTodoStatusRequest("CANCELED"));

        assertThat(
                        calendarService.generate(
                                f.clubId(), f.todoId(), LocalDateTime.parse("2026-09-15T00:00:00")))
                .isZero();
    }

    @Test
    void calendar_finishedOldOccurrence_doesNotCreateDuplicate() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        calendarService.generate(
                f.clubId(), f.todoId(), LocalDateTime.parse("2026-09-15T00:00:00"));
        clubTodoService.completeTodo(f.clubId(), f.todoId(), "calendar-member");

        assertThat(todoItemRepository.findByClubIdOrderByTodoItemIdDesc(f.clubId())).hasSize(2);
    }

    @Test
    void calendar_disabledFeature_pausesGeneration() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        clubFeatureService.updateClubFeatures(
                f.clubId(), "calendar-owner", new UpdateClubFeaturesRequest(List.of("NOTICE")));

        assertThat(
                        calendarService.generate(
                                f.clubId(), f.todoId(), LocalDateTime.parse("2026-09-15T00:00:00")))
                .isZero();
    }

    @Test
    void calendar_cancelThenReopen_restoresSchedule() {
        var f = calendarTodo("2026-08-15T18:00:00", null);

        clubTodoService.updateTodoStatus(
                f.clubId(), f.todoId(), "calendar-owner", new UpdateTodoStatusRequest("CANCELED"));
        clubTodoService.updateTodoStatus(
                f.clubId(), f.todoId(), "calendar-owner", new UpdateTodoStatusRequest("REOPEN"));

        assertThat(
                        calendarService.generate(
                                f.clubId(), f.todoId(), LocalDateTime.parse("2026-09-15T00:00:00")))
                .isEqualTo(1);
    }

    @Test
    void calendar_generatedNext_resetChecklistButKeepsPreviousCheck() {
        var f = calendarTodo("2026-08-15T18:00:00", null);
        var checklist =
                clubTodoCollaborationService.addChecklistItem(
                        f.clubId(),
                        f.todoId(),
                        "calendar-owner",
                        new CreateTodoChecklistItemRequest("기록 확인"));

        clubTodoCollaborationService.updateChecklistItem(
                f.clubId(),
                f.todoId(),
                checklist.todoChecklistItemId(),
                "calendar-owner",
                new UpdateTodoChecklistItemRequest("기록 확인", true));
        calendarService.generate(
                f.clubId(), f.todoId(), LocalDateTime.parse("2026-09-15T00:00:00"));

        var next = todoItemRepository.findByRecurrenceSourceTodoItemId(f.todoId()).orElseThrow();
        var previousCheck =
                todoChecklistItemRepository
                        .findByTodoItemIdOrderBySortOrderAscTodoChecklistItemIdAsc(f.todoId())
                        .getFirst();
        var nextCheck =
                todoChecklistItemRepository
                        .findByTodoItemIdOrderBySortOrderAscTodoChecklistItemIdAsc(
                                next.getTodoItemId())
                        .getFirst();

        assertThat(List.of(previousCheck.isCompleted(), nextCheck.isCompleted()))
                .containsExactly(true, false);
    }

    @Test
    void calendar_oldClientEdit_preservesModeAndSchedule() {
        var f = calendarTodo("2026-08-15T18:00:00", null);
        var current = todoItemRepository.findById(f.todoId()).orElseThrow();
        var response =
                clubTodoService.updateTodo(
                        f.clubId(),
                        f.todoId(),
                        "calendar-owner",
                        new UpdateClubTodoRequest(
                                "설명 수정",
                                "수정",
                                "OPERATIONS",
                                "DIRECT_ASSIGN",
                                current.getAssignedClubProfileId(),
                                "2026-08-15T18:00:00",
                                null,
                                "NORMAL",
                                1,
                                null,
                                null,
                                null,
                                null,
                                "MONTHLY",
                                1,
                                null));

        assertThat(List.of(response.recurrenceMode(), response.nextOccurrenceAt()))
                .containsExactly("CALENDAR", "2026-09-15T00:00:00");
    }

    @BeforeEach
    void setUp() {
        todoCommentRepository.deleteAll();
        todoChecklistItemRepository.deleteAll();
        todoItemApplicationRepository.deleteAll();
        todoItemAssigneeRepository.deleteAll();
        todoItemRepository.deleteAll();
        decisionRecordRepository.deleteAll();
        clubMemberPositionRepository.deleteAll();
        clubPositionPermissionRepository.deleteAll();
        clubPositionRepository.deleteAll();
        clubFeatureRepository.deleteAll();
        clubProfileRepository.deleteAll();
        clubMemberRepository.deleteAll();
        clubRepository.deleteAll();
        profileUserRepository.deleteAll();
        seedFeatureCatalogs(featureCatalogRepository);
    }

    @Test
    void createTodo_directAssignWithoutAssignee_throwsValidation() {
        Long clubId = createEnabledClub("todo-owner-001", "Todo Owner", "Todo Club 1");

        assertThatThrownBy(
                        () ->
                                clubTodoService.createTodo(
                                        clubId,
                                        "todo-owner-001",
                                        new CreateClubTodoRequest(
                                                "운영 공지 정리",
                                                "이번 주 공지 정리",
                                                "OPERATIONS",
                                                "DIRECT_ASSIGN",
                                                null,
                                                null)))
                .hasMessageContaining("담당자를 선택");
    }

    @Test
    void createTodo_openSupportWithAssignee_throwsValidation() {
        Long clubId = createEnabledClub("todo-owner-002", "Todo Owner 2", "Todo Club 2");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-002", "Todo Member 2");

        assertThatThrownBy(
                        () ->
                                clubTodoService.createTodo(
                                        clubId,
                                        "todo-owner-002",
                                        new CreateClubTodoRequest(
                                                "장비 운반",
                                                "행사 장비를 같이 옮깁니다.",
                                                "VOLUNTEER",
                                                "OPEN_SUPPORT",
                                                memberClubProfileId,
                                                null)))
                .hasMessageContaining("담당자를 비워");
    }

    @Test
    void claimTodo_openSupport_unassigned_createsApplication() {
        Long clubId = createEnabledClub("todo-owner-003", "Todo Owner 3", "Todo Club 3");

        addActiveMember(clubId, "todo-member-003", "Todo Member 3");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-003",
                                new CreateClubTodoRequest(
                                        "현장 안내",
                                        "입구 안내를 맡아주세요.",
                                        "VOLUNTEER",
                                        "OPEN_SUPPORT",
                                        null,
                                        null))
                        .todoItemId();

        var claimed = clubTodoService.claimTodo(clubId, todoItemId, "todo-member-003");

        assertThat(claimed.statusCode()).isEqualTo("OPEN");
        assertThat(claimed.assignedDisplayName()).isNull();

        var applications =
                todoItemApplicationRepository
                        .findByTodoItemIdOrderByCreateDateAscTodoItemApplicationIdAsc(todoItemId);

        assertThat(applications)
                .singleElement()
                .satisfies(
                        application -> {
                            assertThat(application.getApplicationStatus()).isEqualTo("APPLIED");
                        });
    }

    @Test
    void applyTodo_directAssign_throwsValidation() {
        Long clubId = createEnabledClub("todo-owner-003a", "Todo Owner 3A", "Todo Club 3A");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-003a", "Todo Member 3A");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-003a",
                                new CreateClubTodoRequest(
                                        "운영 총괄",
                                        null,
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        memberClubProfileId,
                                        null))
                        .todoItemId();

        assertThatThrownBy(
                        () ->
                                clubTodoService.applyTodo(
                                        clubId,
                                        todoItemId,
                                        "todo-member-003a",
                                        new CreateTodoApplicationRequest("신청 불가 케이스")))
                .hasMessageContaining("신청 가능한 업무만");
    }

    @Test
    void claimTodo_alreadyApplied_throwsConflict() {
        Long clubId = createEnabledClub("todo-owner-004", "Todo Owner 4", "Todo Club 4");

        addActiveMember(clubId, "todo-member-004a", "Todo Member 4A");
        addActiveMember(clubId, "todo-member-004b", "Todo Member 4B");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-004",
                                new CreateClubTodoRequest(
                                        "현수막 설치", null, "VOLUNTEER", "OPEN_SUPPORT", null, null))
                        .todoItemId();

        clubTodoService.claimTodo(clubId, todoItemId, "todo-member-004a");

        assertThatThrownBy(() -> clubTodoService.claimTodo(clubId, todoItemId, "todo-member-004a"))
                .hasMessageContaining("이미 신청한 업무");
    }

    @Test
    void completeTodo_openSupport_withoutClaim_throwsForbidden() {
        Long clubId = createEnabledClub("todo-owner-005", "Todo Owner 5", "Todo Club 5");

        addActiveMember(clubId, "todo-member-005", "Todo Member 5");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-005",
                                new CreateClubTodoRequest(
                                        "테이블 세팅", null, "VOLUNTEER", "OPEN_SUPPORT", null, null))
                        .todoItemId();

        assertThatThrownBy(
                        () -> clubTodoService.completeTodo(clubId, todoItemId, "todo-member-005"))
                .hasMessageContaining("배정된 업무");
    }

    @Test
    void completeTodo_notAssignee_throwsForbidden() {
        Long clubId = createEnabledClub("todo-owner-006", "Todo Owner 6", "Todo Club 6");
        Long assignedClubProfileId = addActiveMember(clubId, "todo-member-006a", "Todo Member 6A");

        addActiveMember(clubId, "todo-member-006b", "Todo Member 6B");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-006",
                                new CreateClubTodoRequest(
                                        "정산표 작성",
                                        null,
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        assignedClubProfileId,
                                        null))
                        .todoItemId();

        assertThatThrownBy(
                        () -> clubTodoService.completeTodo(clubId, todoItemId, "todo-member-006b"))
                .hasMessageContaining("배정된 업무");
    }

    @Test
    void updateStatus_terminalToTerminal_invalidTransition_throwsValidation() {
        Long clubId = createEnabledClub("todo-owner-007", "Todo Owner 7", "Todo Club 7");
        Long assignedClubProfileId = addActiveMember(clubId, "todo-member-007", "Todo Member 7");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-007",
                                new CreateClubTodoRequest(
                                        "대진표 업로드",
                                        null,
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        assignedClubProfileId,
                                        null))
                        .todoItemId();

        clubTodoService.updateTodoStatus(
                clubId, todoItemId, "todo-owner-007", new UpdateTodoStatusRequest("COMPLETED"));

        assertThatThrownBy(
                        () ->
                                clubTodoService.updateTodoStatus(
                                        clubId,
                                        todoItemId,
                                        "todo-owner-007",
                                        new UpdateTodoStatusRequest("CANCELED")))
                .hasMessageContaining("먼저 다시 열어야");
    }

    @Test
    void updateStatus_reopenDirectAssign_keepsAssigneeAndReturnsOpen() {
        Long clubId = createEnabledClub("todo-owner-007a", "Todo Owner 7A", "Todo Club 7A");
        Long assignedClubProfileId = addActiveMember(clubId, "todo-member-007a", "Todo Member 7A");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-007a",
                                new CreateClubTodoRequest(
                                        "리스트 정리",
                                        null,
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        assignedClubProfileId,
                                        null))
                        .todoItemId();

        clubTodoService.completeTodo(clubId, todoItemId, "todo-member-007a");

        var reopened =
                clubTodoService.updateTodoStatus(
                        clubId,
                        todoItemId,
                        "todo-owner-007a",
                        new UpdateTodoStatusRequest("REOPEN"));

        assertThat(reopened.statusCode()).isEqualTo("OPEN");
        assertThat(reopened.assignedClubProfileId()).isEqualTo(assignedClubProfileId);

        TodoItem updated = todoItemRepository.findById(todoItemId).orElseThrow();

        assertThat(updated.getCompletedAt()).isNull();
        assertThat(updated.getCompletedByClubProfileId()).isNull();
    }

    @Test
    void updateStatus_resetOpenSupportToOpen_clearsAssignee() {
        Long clubId = createEnabledClub("todo-owner-007aa", "Todo Owner 7AA", "Todo Club 7AA");

        addActiveMember(clubId, "todo-member-007aa", "Todo Member 7AA");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-007aa",
                                new CreateClubTodoRequest(
                                        "행사 안내", null, "VOLUNTEER", "OPEN_SUPPORT", null, null))
                        .todoItemId();

        clubTodoService.claimTodo(clubId, todoItemId, "todo-member-007aa");

        Long applicationId =
                todoItemApplicationRepository
                        .findByTodoItemIdOrderByCreateDateAscTodoItemApplicationIdAsc(todoItemId)
                        .get(0)
                        .getTodoItemApplicationId();

        clubTodoService.reviewTodoApplication(
                clubId,
                todoItemId,
                applicationId,
                "todo-owner-007aa",
                new ReviewTodoItemApplicationRequest("SELECTED", null));

        var reset =
                clubTodoService.updateTodoStatus(
                        clubId,
                        todoItemId,
                        "todo-owner-007aa",
                        new UpdateTodoStatusRequest("OPEN"));

        assertThat(reset.statusCode()).isEqualTo("OPEN");
        assertThat(reset.assignedClubProfileId()).isNull();

        TodoItem updated = todoItemRepository.findById(todoItemId).orElseThrow();

        assertThat(updated.getAssignedClubProfileId()).isNull();
        assertThat(updated.getAssignedByClubProfileId()).isNull();
        assertThat(
                        todoItemApplicationRepository
                                .findById(applicationId)
                                .orElseThrow()
                                .getApplicationStatus())
                .isEqualTo("REJECTED");
    }

    @Test
    void updateStatus_reopenOpenSupport_returnsClaimableOpenTodo() {
        Long clubId = createEnabledClub("todo-owner-007ab", "Todo Owner 7AB", "Todo Club 7AB");

        addActiveMember(clubId, "todo-member-007ab", "Todo Member 7AB");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-007ab",
                                new CreateClubTodoRequest(
                                        "현장 유도", null, "VOLUNTEER", "OPEN_SUPPORT", null, null))
                        .todoItemId();

        clubTodoService.claimTodo(clubId, todoItemId, "todo-member-007ab");

        Long applicationId =
                todoItemApplicationRepository
                        .findByTodoItemIdOrderByCreateDateAscTodoItemApplicationIdAsc(todoItemId)
                        .get(0)
                        .getTodoItemApplicationId();

        clubTodoService.reviewTodoApplication(
                clubId,
                todoItemId,
                applicationId,
                "todo-owner-007ab",
                new ReviewTodoItemApplicationRequest("SELECTED", null));
        clubTodoService.completeTodo(clubId, todoItemId, "todo-member-007ab");

        var reopened =
                clubTodoService.updateTodoStatus(
                        clubId,
                        todoItemId,
                        "todo-owner-007ab",
                        new UpdateTodoStatusRequest("REOPEN"));

        assertThat(reopened.statusCode()).isEqualTo("OPEN");
        assertThat(reopened.assignedClubProfileId()).isNull();

        TodoItem updated = todoItemRepository.findById(todoItemId).orElseThrow();

        assertThat(updated.getAssignedClubProfileId()).isNull();
        assertThat(updated.getAssignedByClubProfileId()).isNull();
        assertThat(updated.getCompletedAt()).isNull();
        assertThat(updated.getCompletedByClubProfileId()).isNull();

        var todos = clubTodoService.getTodos(clubId, "todo-member-007ab");

        assertThat(todos.claimableTodos()).extracting("todoItemId").contains(todoItemId);
    }

    @Test
    void reviewTodoApplication_select_assignsTodoAndRejectsOthers() {
        Long clubId = createEnabledClub("todo-owner-007ad", "Todo Owner 7AD", "Todo Club 7AD");

        addActiveMember(clubId, "todo-member-007ad-a", "Todo Member 7AD A");
        addActiveMember(clubId, "todo-member-007ad-b", "Todo Member 7AD B");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-007ad",
                                new CreateClubTodoRequest(
                                        "부스 운영", null, "VOLUNTEER", "OPEN_SUPPORT", null, null))
                        .todoItemId();

        clubTodoService.applyTodo(
                clubId,
                todoItemId,
                "todo-member-007ad-a",
                new CreateTodoApplicationRequest("오전 가능"));
        clubTodoService.applyTodo(
                clubId,
                todoItemId,
                "todo-member-007ad-b",
                new CreateTodoApplicationRequest("오후 가능"));

        Long selectedApplicationId =
                todoItemApplicationRepository
                        .findByTodoItemIdAndClubProfileId(
                                todoItemId, findClubProfileId(clubId, "todo-member-007ad-a"))
                        .orElseThrow()
                        .getTodoItemApplicationId();

        var reviewed =
                clubTodoService.reviewTodoApplication(
                        clubId,
                        todoItemId,
                        selectedApplicationId,
                        "todo-owner-007ad",
                        new ReviewTodoItemApplicationRequest("SELECTED", "현장 선발"));

        assertThat(reviewed.applicationStatus()).isEqualTo("SELECTED");

        TodoItem updated = todoItemRepository.findById(todoItemId).orElseThrow();

        assertThat(updated.getStatusCode()).isEqualTo("IN_PROGRESS");
        assertThat(updated.getAssignedClubProfileId())
                .isEqualTo(findClubProfileId(clubId, "todo-member-007ad-a"));
        assertThat(
                        todoItemApplicationRepository
                                .findByTodoItemIdAndClubProfileId(
                                        todoItemId,
                                        findClubProfileId(clubId, "todo-member-007ad-b"))
                                .orElseThrow()
                                .getApplicationStatus())
                .isEqualTo("REJECTED");
    }

    @Test
    void cancelMyTodoApplication_applied_success() {
        Long clubId = createEnabledClub("todo-owner-007ae", "Todo Owner 7AE", "Todo Club 7AE");

        addActiveMember(clubId, "todo-member-007ae", "Todo Member 7AE");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-007ae",
                                new CreateClubTodoRequest(
                                        "배너 설치", null, "VOLUNTEER", "OPEN_SUPPORT", null, null))
                        .todoItemId();

        clubTodoService.applyTodo(
                clubId,
                todoItemId,
                "todo-member-007ae",
                new CreateTodoApplicationRequest("설치 경험 있음"));

        var canceled =
                clubTodoService.cancelMyTodoApplication(clubId, todoItemId, "todo-member-007ae");

        assertThat(canceled.applicationStatus()).isEqualTo("WITHDRAWN");
    }

    @Test
    void updateStatus_reopenNonTerminal_throwsValidation() {
        Long clubId = createEnabledClub("todo-owner-007ac", "Todo Owner 7AC", "Todo Club 7AC");
        Long assignedClubProfileId =
                addActiveMember(clubId, "todo-member-007ac", "Todo Member 7AC");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-007ac",
                                new CreateClubTodoRequest(
                                        "문서 검토",
                                        null,
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        assignedClubProfileId,
                                        null))
                        .todoItemId();

        assertThatThrownBy(
                        () ->
                                clubTodoService.updateTodoStatus(
                                        clubId,
                                        todoItemId,
                                        "todo-owner-007ac",
                                        new UpdateTodoStatusRequest("REOPEN")))
                .hasMessageContaining("완료되거나 취소된 업무");
    }

    @Test
    void updateTodo_metadataOnly_keepsInactiveDirectAssignee() {
        Long clubId = createEnabledClub("todo-owner-007b", "Todo Owner 7B", "Todo Club 7B");
        Long assignedClubProfileId = addActiveMember(clubId, "todo-member-007b", "Todo Member 7B");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-007b",
                                new CreateClubTodoRequest(
                                        "자료 취합",
                                        "원본 설명",
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        assignedClubProfileId,
                                        null))
                        .todoItemId();

        markMemberInactive(assignedClubProfileId);

        var updated =
                clubTodoService.updateTodo(
                        clubId,
                        todoItemId,
                        "todo-owner-007b",
                        new UpdateClubTodoRequest(
                                "자료 취합 수정",
                                "수정 설명",
                                "OPERATIONS",
                                "DIRECT_ASSIGN",
                                assignedClubProfileId,
                                null));

        assertThat(updated.assignedClubProfileId()).isEqualTo(assignedClubProfileId);
        assertThat(updated.title()).isEqualTo("자료 취합 수정");
    }

    @Test
    void updateTodo_reassignToInactiveMember_throwsValidation() {
        Long clubId = createEnabledClub("todo-owner-007c", "Todo Owner 7C", "Todo Club 7C");
        Long activeClubProfileId =
                addActiveMember(clubId, "todo-member-007c-a", "Todo Member 7C A");
        Long inactiveClubProfileId =
                addActiveMember(clubId, "todo-member-007c-b", "Todo Member 7C B");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-007c",
                                new CreateClubTodoRequest(
                                        "현장 브리핑",
                                        "원본 설명",
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        activeClubProfileId,
                                        null))
                        .todoItemId();

        markMemberInactive(inactiveClubProfileId);

        assertThatThrownBy(
                        () ->
                                clubTodoService.updateTodo(
                                        clubId,
                                        todoItemId,
                                        "todo-owner-007c",
                                        new UpdateClubTodoRequest(
                                                "현장 브리핑",
                                                "원본 설명",
                                                "OPERATIONS",
                                                "DIRECT_ASSIGN",
                                                inactiveClubProfileId,
                                                null)))
                .hasMessageContaining("현재 활성 멤버에게만 업무를 배정");
    }

    @Test
    void getTodos_overdueComputedNotPersisted() {
        Long clubId = createEnabledClub("todo-owner-008", "Todo Owner 8", "Todo Club 8");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-008", "Todo Member 8");
        String overdueDueAt =
                LocalDateTime.now().minusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);

        clubTodoService.createTodo(
                clubId,
                "todo-owner-008",
                new CreateClubTodoRequest(
                        "마감 지난 업무",
                        null,
                        "OPERATIONS",
                        "DIRECT_ASSIGN",
                        memberClubProfileId,
                        overdueDueAt));

        var todos = clubTodoService.getTodos(clubId, "todo-member-008");

        assertThat(todos.overdueCount()).isEqualTo(1);
        assertThat(todos.myTodos())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.overdue()).isTrue();
                            assertThat(item.statusCode()).isEqualTo("OPEN");
                        });
    }

    @Test
    void getTodos_claimableSizeSmallerThanOpenCount_reportsMoreItems() {
        Long clubId = createEnabledClub("todo-owner-008a", "Todo Owner 8A", "Todo Club 8A");

        addActiveMember(clubId, "todo-member-008a", "Todo Member 8A");

        for (int index = 1; index <= 10; index++) {
            clubTodoService.createTodo(
                    clubId,
                    "todo-owner-008a",
                    new CreateClubTodoRequest(
                            "모집 업무 " + index, null, "VOLUNTEER", "OPEN_SUPPORT", null, null));
        }

        var todos = clubTodoService.getTodos(clubId, "todo-member-008a", 3);

        assertThat(
                        List.of(
                                todos.claimableOpenCount(),
                                todos.claimableTodos().size(),
                                todos.hasMoreClaimable()))
                .containsExactly(10, 3, true);
    }

    @Test
    void featureDisabled_allTodoApis_forbidden() {
        Long clubId = createClub("todo-owner-009", "Todo Owner 9", "Todo Club 9");

        assertThatThrownBy(() -> clubTodoService.getTodos(clubId, "todo-owner-009"))
                .hasMessageContaining("할 일 기능이 활성화되지 않았습니다");
    }

    @Test
    void getAdminTodos_viewOnlyMember_canAccessWithReadOnlyFlags() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-009b", "Todo Owner 9B", "Todo Club 9B");
        Long viewerClubProfileId = addActiveMember(clubId, "todo-viewer-009b", "Todo Viewer 9B");

        grantPermission(clubId, viewerClubProfileId, "TODO_VIEW", "todo-owner-009b");

        clubTodoService.createTodo(
                clubId,
                "todo-owner-009b",
                new CreateClubTodoRequest(
                        "운영 확인", "조회 권한 테스트", "OPERATIONS", "OPEN_SUPPORT", null, null));

        var response =
                clubTodoService.getAdminTodos(
                        clubId, "todo-viewer-009b", null, null, null, null, null);

        assertThat(response.items()).hasSize(1);
        assertThat(response.canCreate()).isFalse();
        assertThat(response.canAssign()).isFalse();
        assertThat(response.canManageStatus()).isFalse();
    }

    @Test
    void getAdminTodos_applicationFilter_applied_onlyReturnsAppliedTodos() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-009ba", "Todo Owner 9BA", "Todo Club 9BA");

        addActiveMember(clubId, "todo-member-009ba", "Todo Member 9BA");

        Long appliedTodoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-009ba",
                                new CreateClubTodoRequest(
                                        "현장 접수", null, "VOLUNTEER", "OPEN_SUPPORT", null, null))
                        .todoItemId();
        Long selectedTodoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-009ba",
                                new CreateClubTodoRequest(
                                        "상황실 운영", null, "VOLUNTEER", "OPEN_SUPPORT", null, null))
                        .todoItemId();

        clubTodoService.applyTodo(
                clubId,
                appliedTodoItemId,
                "todo-member-009ba",
                new CreateTodoApplicationRequest("대기 신청"));
        clubTodoService.applyTodo(
                clubId,
                selectedTodoItemId,
                "todo-member-009ba",
                new CreateTodoApplicationRequest("선정 신청"));

        Long selectedApplicationId =
                todoItemApplicationRepository
                        .findByTodoItemIdOrderByCreateDateAscTodoItemApplicationIdAsc(
                                selectedTodoItemId)
                        .get(0)
                        .getTodoItemApplicationId();

        clubTodoService.reviewTodoApplication(
                clubId,
                selectedTodoItemId,
                selectedApplicationId,
                "todo-owner-009ba",
                new ReviewTodoItemApplicationRequest("SELECTED", null));

        var response =
                clubTodoService.getAdminTodos(
                        clubId, "todo-owner-009ba", null, null, "APPLIED", null, null);

        assertThat(response.items()).extracting("todoItemId").contains(appliedTodoItemId);
        assertThat(response.items()).extracting("todoItemId").doesNotContain(selectedTodoItemId);
    }

    @Test
    void createTodo_createOnly_openSupport_success() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-009c", "Todo Owner 9C", "Todo Club 9C");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-009c", "Todo Member 9C");

        grantPermission(clubId, memberClubProfileId, "TODO_CREATE", "todo-owner-009c");

        var created =
                clubTodoService.createTodo(
                        clubId,
                        "todo-member-009c",
                        new CreateClubTodoRequest(
                                "현장 정리", "생성 권한 테스트", "VOLUNTEER", "OPEN_SUPPORT", null, null));

        assertThat(created.assignmentMode()).isEqualTo("OPEN_SUPPORT");
        assertThat(created.assignedClubProfileId()).isNull();
    }

    @Test
    void createTodo_createOnly_directAssign_forbidden() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-009d", "Todo Owner 9D", "Todo Club 9D");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-009d", "Todo Member 9D");

        grantPermission(clubId, memberClubProfileId, "TODO_CREATE", "todo-owner-009d");

        assertThatThrownBy(
                        () ->
                                clubTodoService.createTodo(
                                        clubId,
                                        "todo-member-009d",
                                        new CreateClubTodoRequest(
                                                "직접 배정 생성",
                                                "배정 권한 없음",
                                                "OPERATIONS",
                                                "DIRECT_ASSIGN",
                                                memberClubProfileId,
                                                null)))
                .hasMessageContaining("담당자를 배정할 권한");
    }

    @Test
    void createTodo_assignOnly_forbidden() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-009e", "Todo Owner 9E", "Todo Club 9E");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-009e", "Todo Member 9E");

        grantPermission(clubId, memberClubProfileId, "TODO_ASSIGN", "todo-owner-009e");

        assertThatThrownBy(
                        () ->
                                clubTodoService.createTodo(
                                        clubId,
                                        "todo-member-009e",
                                        new CreateClubTodoRequest(
                                                "생성 불가",
                                                "배정 전용 권한",
                                                "OPERATIONS",
                                                "OPEN_SUPPORT",
                                                null,
                                                null)))
                .hasMessageContaining("등록할 권한");
    }

    @Test
    void updateTodo_assignOnly_cannotChangeMetadata() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-010", "Todo Owner 10", "Todo Club 10");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-010", "Todo Member 10");

        grantPermission(clubId, memberClubProfileId, "TODO_ASSIGN", "todo-owner-010");

        var created =
                clubTodoService.createTodo(
                        clubId,
                        "todo-owner-010",
                        new CreateClubTodoRequest(
                                "운영 체크리스트", "원본 설명", "OPERATIONS", "OPEN_SUPPORT", null, null));

        assertThatThrownBy(
                        () ->
                                clubTodoService.updateTodo(
                                        clubId,
                                        created.todoItemId(),
                                        "todo-member-010",
                                        new UpdateClubTodoRequest(
                                                "바뀐 제목",
                                                "원본 설명",
                                                "OPERATIONS",
                                                "OPEN_SUPPORT",
                                                null,
                                                null)))
                .hasMessageContaining("기본 정보를 수정할 권한");
    }

    @Test
    void updateTodo_assignOnly_canChangeAssignment() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-011", "Todo Owner 11", "Todo Club 11");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-011", "Todo Member 11");

        grantPermission(clubId, memberClubProfileId, "TODO_ASSIGN", "todo-owner-011");

        var created =
                clubTodoService.createTodo(
                        clubId,
                        "todo-owner-011",
                        new CreateClubTodoRequest(
                                "현장 운영", "원본 설명", "OPERATIONS", "OPEN_SUPPORT", null, null));

        var updated =
                clubTodoService.updateTodo(
                        clubId,
                        created.todoItemId(),
                        "todo-member-011",
                        new UpdateClubTodoRequest(
                                "현장 운영",
                                "원본 설명",
                                "OPERATIONS",
                                "DIRECT_ASSIGN",
                                memberClubProfileId,
                                null));

        assertThat(updated.assignedClubProfileId()).isEqualTo(memberClubProfileId);
        assertThat(updated.assignedDisplayName()).isEqualTo("Todo Member 11");
    }

    @Test
    void updateTodo_createOnly_cannotChangeAssignment() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-012", "Todo Owner 12", "Todo Club 12");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-012", "Todo Member 12");

        grantPermission(clubId, memberClubProfileId, "TODO_CREATE", "todo-owner-012");

        var created =
                clubTodoService.createTodo(
                        clubId,
                        "todo-owner-012",
                        new CreateClubTodoRequest(
                                "게시판 정리", "원본 설명", "OPERATIONS", "OPEN_SUPPORT", null, null));

        assertThatThrownBy(
                        () ->
                                clubTodoService.updateTodo(
                                        clubId,
                                        created.todoItemId(),
                                        "todo-member-012",
                                        new UpdateClubTodoRequest(
                                                "게시판 정리",
                                                "원본 설명",
                                                "OPERATIONS",
                                                "DIRECT_ASSIGN",
                                                memberClubProfileId,
                                                null)))
                .hasMessageContaining("담당자를 조정할 권한");
    }

    @Test
    void updateTodo_createOnly_canChangeMetadata() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-013", "Todo Owner 13", "Todo Club 13");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-013", "Todo Member 13");

        grantPermission(clubId, memberClubProfileId, "TODO_CREATE", "todo-owner-013");

        var created =
                clubTodoService.createTodo(
                        clubId,
                        "todo-owner-013",
                        new CreateClubTodoRequest(
                                "SNS 업로드", "원본 설명", "OPERATIONS", "OPEN_SUPPORT", null, null));

        var updated =
                clubTodoService.updateTodo(
                        clubId,
                        created.todoItemId(),
                        "todo-member-013",
                        new UpdateClubTodoRequest(
                                "SNS 업로드 수정", "수정 설명", "OPERATIONS", "OPEN_SUPPORT", null, null));

        assertThat(updated.title()).isEqualTo("SNS 업로드 수정");
        assertThat(updated.description()).isEqualTo("수정 설명");
    }

    @Test
    void updateTodo_createOnly_preservesAssignedByWhenMetadataChanges() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-014", "Todo Owner 14", "Todo Club 14");
        Long ownerClubProfileId = findClubProfileId(clubId, "todo-owner-014");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-014", "Todo Member 14");

        grantPermission(clubId, memberClubProfileId, "TODO_CREATE", "todo-owner-014");

        var created =
                clubTodoService.createTodo(
                        clubId,
                        "todo-owner-014",
                        new CreateClubTodoRequest(
                                "출석 체크 보조",
                                "원본 설명",
                                "OPERATIONS",
                                "DIRECT_ASSIGN",
                                memberClubProfileId,
                                null));

        clubTodoService.updateTodo(
                clubId,
                created.todoItemId(),
                "todo-member-014",
                new UpdateClubTodoRequest(
                        "출석 체크 보조 수정",
                        "수정 설명",
                        "OPERATIONS",
                        "DIRECT_ASSIGN",
                        memberClubProfileId,
                        null));

        TodoItem updated = todoItemRepository.findById(created.todoItemId()).orElseThrow();

        assertThat(updated.getAssignedByClubProfileId()).isEqualTo(ownerClubProfileId);
    }

    @Test
    void deleteTodo_admin_success_archivesTodoAndPreservesApplications() {
        Long clubId = createEnabledClub("todo-owner-015", "Todo Owner 15", "Todo Club 15");

        addActiveMember(clubId, "todo-member-015", "Todo Member 15");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-015",
                                new CreateClubTodoRequest(
                                        "현장 지원 정리",
                                        "삭제 테스트",
                                        "VOLUNTEER",
                                        "OPEN_SUPPORT",
                                        null,
                                        null))
                        .todoItemId();

        clubTodoService.applyTodo(
                clubId, todoItemId, "todo-member-015", new CreateTodoApplicationRequest("삭제 전 신청"));

        clubTodoService.deleteTodo(clubId, todoItemId, "todo-owner-015");

        assertThat(todoItemRepository.findById(todoItemId))
                .get()
                .extracting(TodoItem::getStatusCode)
                .isEqualTo("CANCELED");
        assertThat(
                        todoItemApplicationRepository
                                .findByTodoItemIdOrderByCreateDateAscTodoItemApplicationIdAsc(
                                        todoItemId))
                .singleElement()
                .satisfies(
                        application ->
                                assertThat(application.getApplicationStatus())
                                        .isEqualTo("REJECTED"));
    }

    @Test
    void deleteTodo_memberWithDeletePermission_success() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-016", "Todo Owner 16", "Todo Club 16");
        Long memberClubProfileId = addActiveMember(clubId, "todo-member-016", "Todo Member 16");

        grantPermission(clubId, memberClubProfileId, "TODO_DELETE_ANY", "todo-owner-016");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-016",
                                new CreateClubTodoRequest(
                                        "운영 삭제 권한 테스트",
                                        null,
                                        "OPERATIONS",
                                        "OPEN_SUPPORT",
                                        null,
                                        null))
                        .todoItemId();

        clubTodoService.deleteTodo(clubId, todoItemId, "todo-member-016");

        assertThat(todoItemRepository.findById(todoItemId))
                .get()
                .extracting(TodoItem::getStatusCode)
                .isEqualTo("CANCELED");
    }

    @Test
    void deleteTodo_memberWithoutDeletePermission_forbidden() {
        Long clubId =
                createEnabledClubWithRoleManagement(
                        "todo-owner-017", "Todo Owner 17", "Todo Club 17");

        addActiveMember(clubId, "todo-member-017", "Todo Member 17");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-017",
                                new CreateClubTodoRequest(
                                        "삭제 권한 없는 멤버",
                                        null,
                                        "OPERATIONS",
                                        "OPEN_SUPPORT",
                                        null,
                                        null))
                        .todoItemId();

        assertThatThrownBy(() -> clubTodoService.deleteTodo(clubId, todoItemId, "todo-member-017"))
                .hasMessageContaining("삭제할 권한");
    }

    @Test
    void createTodo_multipleDirectAssignees_returnsAllAssignees() {
        Long clubId = createEnabledClub("todo-owner-multi", "Todo Owner Multi", "Todo Club Multi");
        Long firstAssigneeId =
                addActiveMember(clubId, "todo-member-multi-a", "Todo Member Multi A");
        Long secondAssigneeId =
                addActiveMember(clubId, "todo-member-multi-b", "Todo Member Multi B");

        var created =
                clubTodoService.createTodo(
                        clubId,
                        "todo-owner-multi",
                        new CreateClubTodoRequest(
                                "복수 담당 업무",
                                "두 명이 함께 처리합니다.",
                                "OPERATIONS",
                                "DIRECT_ASSIGN",
                                null,
                                "2026-08-20T18:00:00",
                                List.of(firstAssigneeId, secondAssigneeId),
                                "URGENT",
                                null,
                                "2026-08-20T16:00:00",
                                "2026-08-20T18:00:00",
                                null));

        assertThat(created.assignees())
                .extracting("clubProfileId")
                .containsExactly(firstAssigneeId, secondAssigneeId);
    }

    @Test
    void reviewTodoApplication_capacityTwo_keepsSecondSeatOpen() {
        Long clubId =
                createEnabledClub(
                        "todo-owner-capacity", "Todo Owner Capacity", "Todo Club Capacity");

        addActiveMember(clubId, "todo-member-capacity-a", "Todo Member Capacity A");
        addActiveMember(clubId, "todo-member-capacity-b", "Todo Member Capacity B");

        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-capacity",
                                new CreateClubTodoRequest(
                                        "2인 모집 업무",
                                        null,
                                        "VOLUNTEER",
                                        "OPEN_SUPPORT",
                                        null,
                                        null,
                                        null,
                                        "HIGH",
                                        2,
                                        null,
                                        null,
                                        null))
                        .todoItemId();

        clubTodoService.applyTodo(clubId, todoItemId, "todo-member-capacity-a", null);
        clubTodoService.applyTodo(clubId, todoItemId, "todo-member-capacity-b", null);

        Long firstApplicationId =
                todoItemApplicationRepository
                        .findByTodoItemIdOrderByCreateDateAscTodoItemApplicationIdAsc(todoItemId)
                        .getFirst()
                        .getTodoItemApplicationId();

        clubTodoService.reviewTodoApplication(
                clubId,
                todoItemId,
                firstApplicationId,
                "todo-owner-capacity",
                new ReviewTodoItemApplicationRequest("SELECTED", null));

        var memberView = clubTodoService.getTodos(clubId, "todo-member-capacity-b");

        assertThat(memberView.claimableTodos()).extracting("todoItemId").contains(todoItemId);
    }

    @Test
    void todoCollaboration_assigneeCanCompleteChecklistAndComment() {
        Long clubId =
                createEnabledClub("todo-owner-collab", "Todo Owner Collab", "Todo Club Collab");
        Long assigneeId = addActiveMember(clubId, "todo-member-collab", "Todo Member Collab");
        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-collab",
                                new CreateClubTodoRequest(
                                        "협업 업무",
                                        null,
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        assigneeId,
                                        null))
                        .todoItemId();
        var checklist =
                clubTodoCollaborationService.addChecklistItem(
                        clubId,
                        todoItemId,
                        "todo-member-collab",
                        new CreateTodoChecklistItemRequest("준비물 확인"));

        clubTodoCollaborationService.updateChecklistItem(
                clubId,
                todoItemId,
                checklist.todoChecklistItemId(),
                "todo-member-collab",
                new UpdateTodoChecklistItemRequest("준비물 확인", true));
        clubTodoCollaborationService.addComment(
                clubId,
                todoItemId,
                "todo-member-collab",
                new CreateTodoCommentRequest("준비를 마쳤습니다."));

        var collaboration =
                clubTodoCollaborationService.getCollaboration(
                        clubId, todoItemId, "todo-member-collab");

        assertThat(
                        collaboration.completedChecklistCount() == 1
                                && collaboration.totalChecklistCount() == 1
                                && collaboration.comments().size() == 1)
                .isTrue();
    }

    @Test
    void completeTodo_weeklyRecurrence_createsNextOccurrenceOnce() {
        Long clubId =
                createEnabledClub(
                        "todo-owner-recurring", "Todo Owner Recurring", "Todo Club Recurring");
        Long assigneeId = addActiveMember(clubId, "todo-member-recurring", "Todo Member Recurring");
        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-recurring",
                                new CreateClubTodoRequest(
                                        "주간 장비 점검",
                                        "매주 장비 상태를 확인합니다.",
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        null,
                                        "2026-08-20T18:00:00",
                                        List.of(assigneeId),
                                        "HIGH",
                                        null,
                                        "2026-08-20T17:00:00",
                                        "2026-08-20T18:00:00",
                                        null,
                                        null,
                                        "WEEKLY",
                                        1,
                                        "2026-09-30"))
                        .todoItemId();

        clubTodoCollaborationService.addChecklistItem(
                clubId,
                todoItemId,
                "todo-owner-recurring",
                new CreateTodoChecklistItemRequest("라켓 수량 확인"));

        clubTodoService.completeTodo(clubId, todoItemId, "todo-member-recurring");

        TodoItem next =
                todoItemRepository.findByRecurrenceSourceTodoItemId(todoItemId).orElseThrow();

        assertThat(
                        List.of(
                                next.getDueAt(),
                                next.getWorkStartAt(),
                                next.getStatusCode(),
                                todoItemAssigneeRepository.countByTodoItemId(next.getTodoItemId()),
                                todoChecklistItemRepository.countByTodoItemId(
                                        next.getTodoItemId())))
                .containsExactly(
                        LocalDateTime.parse("2026-08-27T18:00:00"),
                        LocalDateTime.parse("2026-08-27T17:00:00"),
                        "OPEN",
                        1L,
                        1L);
    }

    @Test
    void updateTodoStatus_reopenRecurringSourceWithNextOccurrence_throwsValidation() {
        Long clubId =
                createEnabledClub("todo-owner-reopen", "Todo Owner Reopen", "Todo Club Reopen");
        Long assigneeId = addActiveMember(clubId, "todo-member-reopen", "Todo Member Reopen");
        Long todoItemId =
                clubTodoService
                        .createTodo(
                                clubId,
                                "todo-owner-reopen",
                                new CreateClubTodoRequest(
                                        "월간 기록 정리",
                                        null,
                                        "OPERATIONS",
                                        "DIRECT_ASSIGN",
                                        assigneeId,
                                        "2026-08-20T18:00:00",
                                        null,
                                        "NORMAL",
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        "MONTHLY",
                                        1,
                                        null))
                        .todoItemId();

        clubTodoService.completeTodo(clubId, todoItemId, "todo-member-reopen");

        assertThatThrownBy(
                        () ->
                                clubTodoService.updateTodoStatus(
                                        clubId,
                                        todoItemId,
                                        "todo-owner-reopen",
                                        new UpdateTodoStatusRequest("REOPEN")))
                .hasMessageContaining("다음 반복 업무");
    }

    @Test
    void createTodo_linkedMemberDecision_returnsDecisionTitle() {
        Long clubId =
                createEnabledClub(
                        "todo-owner-decision", "Todo Owner Decision", "Todo Club Decision");

        clubFeatureService.updateClubFeatures(
                clubId,
                "todo-owner-decision",
                new UpdateClubFeaturesRequest(List.of("TODO", "DECISION_LOG")));

        Long assigneeId = addActiveMember(clubId, "todo-member-decision", "Todo Member Decision");
        Long ownerClubProfileId = findClubProfileId(clubId, "todo-owner-decision");
        DecisionRecord decision =
                decisionRecordRepository.save(
                        DecisionRecord.builder()
                                .clubId(clubId)
                                .clubOperatingTermId(null)
                                .recordType("DECISION")
                                .statusCode("CONFIRMED")
                                .visibilityScope("MEMBERS")
                                .title("정기 점검 운영 결정")
                                .decisionContent("매주 점검합니다.")
                                .backgroundContext(null)
                                .rationale(null)
                                .meetingAt(null)
                                .effectiveDate(LocalDate.of(2026, 8, 20))
                                .reviewDate(null)
                                .supersedesDecisionRecordId(null)
                                .createdByClubProfileId(ownerClubProfileId)
                                .confirmedByClubProfileId(ownerClubProfileId)
                                .confirmedAt(LocalDateTime.of(2026, 8, 10, 10, 0))
                                .archivedByClubProfileId(null)
                                .archivedAt(null)
                                .deleted(false)
                                .deletedByClubProfileId(null)
                                .deletedAt(null)
                                .build());

        var created =
                clubTodoService.createTodo(
                        clubId,
                        "todo-owner-decision",
                        new CreateClubTodoRequest(
                                "결정 후속 업무",
                                null,
                                "OPERATIONS",
                                "DIRECT_ASSIGN",
                                assigneeId,
                                null,
                                null,
                                "NORMAL",
                                null,
                                null,
                                null,
                                null,
                                decision.getDecisionRecordId(),
                                "NONE",
                                1,
                                null));

        assertThat(created.linkedDecisionTitle()).isEqualTo("정기 점검 운영 결정");
    }

    private Long createEnabledClub(String ownerUserKey, String ownerDisplayName, String clubName) {
        Long clubId = createClub(ownerUserKey, ownerDisplayName, clubName);

        clubFeatureService.updateClubFeatures(
                clubId, ownerUserKey, new UpdateClubFeaturesRequest(List.of("TODO")));

        return clubId;
    }

    private Long createEnabledClubWithRoleManagement(
            String ownerUserKey, String ownerDisplayName, String clubName) {
        Long clubId = createClub(ownerUserKey, ownerDisplayName, clubName);

        clubFeatureService.updateClubFeatures(
                clubId,
                ownerUserKey,
                new UpdateClubFeaturesRequest(List.of("TODO", "ROLE_MANAGEMENT")));

        return clubId;
    }

    private Long createClub(String ownerUserKey, String ownerDisplayName, String clubName) {
        return clubService
                .createClub(
                        ownerUserKey,
                        ownerDisplayName,
                        new CreateClubRequest(
                                clubName, "할 일 테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                .clubId();
    }

    private Long addActiveMember(Long clubId, String userKey, String displayName) {
        Long profileId = profileUserService.resolveProfileId(userKey, displayName);
        ClubMember member =
                clubMemberRepository.save(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(profileId)
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .lastActivityAt(LocalDateTime.now())
                                .build());
        ClubProfile clubProfile =
                clubProfileRepository.save(
                        ClubProfile.builder()
                                .clubMemberId(member.getClubMemberId())
                                .displayName(displayName)
                                .tagline(null)
                                .introText(null)
                                .avatarFileName(null)
                                .build());

        return clubProfile.getClubProfileId();
    }

    private TodoItem filterTodo(
            Long clubId,
            String title,
            String status,
            String mode,
            LocalDateTime dueAt,
            Long assignee) {
        return todoItemRepository.save(
                TodoItem.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(findClubProfileId(clubId, "filter-owner"))
                        .title(title)
                        .description("필터 검증 본문")
                        .statusCode(status)
                        .todoType("OPERATIONS")
                        .assignmentMode(mode)
                        .dueAt(dueAt)
                        .assignedClubProfileId(assignee)
                        .build());
    }

    @Test
    void getAdminTodos_combinedFilters_appliesBeforeCursorPagination() {
        Long clubId = createEnabledClub("filter-owner", "운영자", "필터 모임");
        Long member = addActiveMember(clubId, "filter-member", "담당자");
        var day = LocalDate.now().atStartOfDay();
        var older = filterTodo(clubId, "정산 준비", "OPEN", "DIRECT_ASSIGN", day.plusHours(14), member);
        var newer =
                filterTodo(
                        clubId, "정산 확인", "IN_PROGRESS", "DIRECT_ASSIGN", day.plusHours(16), member);

        for (int i = 0; i < 15; i++) {
            filterTodo(clubId, "다른 업무", "OPEN", "DIRECT_ASSIGN", day.plusHours(18), member);
        }

        filterTodo(clubId, "정산 완료", "COMPLETED", "DIRECT_ASSIGN", day.plusHours(18), member);
        filterTodo(clubId, "정산 다른 날", "OPEN", "DIRECT_ASSIGN", day.plusDays(8), member);

        var filters = new AdminTodoFilters("정산", "TODAY", "DIRECT_ASSIGN", member);
        var first =
                clubTodoService.getAdminTodos(
                        clubId,
                        "filter-owner",
                        "UNFINISHED",
                        "ASSIGNED",
                        null,
                        null,
                        1,
                        null,
                        null,
                        filters);
        var second =
                clubTodoService.getAdminTodos(
                        clubId,
                        "filter-owner",
                        "UNFINISHED",
                        "ASSIGNED",
                        null,
                        first.nextCursorTodoItemId(),
                        1,
                        null,
                        null,
                        filters);

        assertThat(
                        List.of(
                                first.items().getFirst().todoItemId(),
                                first.hasNext(),
                                second.items().getFirst().todoItemId(),
                                second.hasNext()))
                .containsExactly(newer.getTodoItemId(), true, older.getTodoItemId(), false);
    }

    @Test
    void getAdminTodos_literalWildcards_doesNotBroadenSearch() {
        Long clubId = createEnabledClub("filter-owner", "운영자", "필터 모임");
        var wanted = filterTodo(clubId, "100%_확인!", "OPEN", "DIRECT_ASSIGN", null, null);

        filterTodo(clubId, "100회 확인", "OPEN", "DIRECT_ASSIGN", null, null);

        var result =
                clubTodoService.getAdminTodos(
                        clubId,
                        "filter-owner",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new AdminTodoFilters("100%_확인!", null, null, null));

        assertThat(result.items())
                .extracting(TodoSummaryResponse::todoItemId)
                .containsExactly(wanted.getTodoItemId());
    }

    @Test
    void getAdminTodos_sevenDays_excludesOutsideRangeAndIncludesCompleted() {
        Long clubId = createEnabledClub("filter-owner", "운영자", "필터 모임");
        var day = LocalDate.now().atStartOfDay();

        filterTodo(clubId, "이전 날", "OPEN", "DIRECT_ASSIGN", day.minusSeconds(1), null);

        var start = filterTodo(clubId, "오늘", "COMPLETED", "DIRECT_ASSIGN", day, null);
        var end =
                filterTodo(
                        clubId,
                        "7일째",
                        "OPEN",
                        "DIRECT_ASSIGN",
                        day.plusDays(7).minusSeconds(1),
                        null);

        filterTodo(clubId, "8일째", "OPEN", "DIRECT_ASSIGN", day.plusDays(7), null);
        filterTodo(clubId, "기한 없음", "OPEN", "DIRECT_ASSIGN", null, null);

        var result =
                clubTodoService.getAdminTodos(
                        clubId,
                        "filter-owner",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new AdminTodoFilters(null, "NEXT_7_DAYS", null, null));

        assertThat(result.items())
                .extracting(TodoSummaryResponse::todoItemId)
                .containsExactly(end.getTodoItemId(), start.getTodoItemId());
    }

    @Test
    void getAdminTodos_overdue_excludesTerminalAndUndated() {
        Long clubId = createEnabledClub("filter-owner", "운영자", "필터 모임");
        var past = LocalDateTime.now().minusDays(1);
        var overdue = filterTodo(clubId, "지연", "IN_PROGRESS", "DIRECT_ASSIGN", past, null);

        filterTodo(clubId, "완료", "COMPLETED", "DIRECT_ASSIGN", past, null);
        filterTodo(clubId, "취소", "CANCELED", "DIRECT_ASSIGN", past, null);
        filterTodo(clubId, "미정", "OPEN", "DIRECT_ASSIGN", null, null);

        var result =
                clubTodoService.getAdminTodos(
                        clubId,
                        "filter-owner",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new AdminTodoFilters(null, "OVERDUE", null, null));

        assertThat(result.items())
                .extracting(TodoSummaryResponse::todoItemId)
                .containsExactly(overdue.getTodoItemId());
    }

    @Test
    void getAdminTodos_positionAssignment_countsAsAssignedAndMatchesCurrentHolder() {
        Long clubId = createEnabledClubWithRoleManagement("filter-owner", "운영자", "필터 모임");
        Long member = addActiveMember(clubId, "filter-member", "총무");

        grantPermission(clubId, member, "TODO_VIEW", "filter-owner");

        var position =
                clubMemberPositionRepository
                        .findByClubMemberId(
                                clubProfileRepository
                                        .findById(member)
                                        .orElseThrow()
                                        .getClubMemberId())
                        .getFirst();
        var assigned = filterTodo(clubId, "직책 정산", "OPEN", "DIRECT_ASSIGN", null, null);

        assigned.assignToPosition(position.getClubPositionId(), "총무");
        todoItemRepository.save(assigned);

        var unassigned = filterTodo(clubId, "담당 미정", "OPEN", "OPEN_SUPPORT", null, null);
        var byMember =
                clubTodoService.getAdminTodos(
                        clubId,
                        "filter-owner",
                        null,
                        "ASSIGNED",
                        null,
                        null,
                        null,
                        null,
                        null,
                        new AdminTodoFilters(null, "NO_DUE", "DIRECT_ASSIGN", member));
        var noAssignee =
                clubTodoService.getAdminTodos(
                        clubId,
                        "filter-owner",
                        null,
                        "UNASSIGNED",
                        null,
                        null,
                        null,
                        null,
                        null,
                        new AdminTodoFilters(null, null, "OPEN_SUPPORT", null));

        assertThat(
                        List.of(
                                byMember.items().stream()
                                        .map(TodoSummaryResponse::todoItemId)
                                        .toList(),
                                noAssignee.items().stream()
                                        .map(TodoSummaryResponse::todoItemId)
                                        .toList()))
                .containsExactly(
                        List.of(assigned.getTodoItemId()), List.of(unassigned.getTodoItemId()));
    }

    @Test
    void getAdminTodos_otherClubAssignee_doesNotExposeOtherClubTasks() {
        Long clubId = createEnabledClub("filter-owner", "운영자", "필터 모임");

        filterTodo(clubId, "우리 업무", "OPEN", "DIRECT_ASSIGN", null, null);

        Long otherClub = createEnabledClub("other-owner", "다른 운영자", "다른 모임");
        Long otherMember = addActiveMember(otherClub, "other-member", "다른 담당자");

        clubTodoService.createTodo(
                otherClub,
                "other-owner",
                new CreateClubTodoRequest(
                        "비공개 업무", null, "OPERATIONS", "DIRECT_ASSIGN", otherMember, null));

        var result =
                clubTodoService.getAdminTodos(
                        clubId,
                        "filter-owner",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new AdminTodoFilters(null, null, null, otherMember));

        assertThat(result.items()).isEmpty();
    }

    @Test
    void getAdminTodos_invalidFilter_rejectsInsteadOfSilentlyBroadening() {
        Long clubId = createEnabledClub("filter-owner", "운영자", "필터 모임");

        assertThatThrownBy(
                        () ->
                                clubTodoService.getAdminTodos(
                                        clubId,
                                        "filter-owner",
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        new AdminTodoFilters(null, "INVALID", null, null)))
                .hasMessageContaining("마감일 필터");
    }

    private void grantPermission(
            Long clubId, Long memberClubProfileId, String permissionKey, String ownerUserKey) {
        Long ownerClubProfileId = findClubProfileId(clubId, ownerUserKey);
        ClubProfile memberClubProfile =
                clubProfileRepository.findById(memberClubProfileId).orElseThrow();
        ClubPosition position =
                clubPositionRepository.save(
                        ClubPosition.builder()
                                .clubId(clubId)
                                .positionCode("TODO_" + permissionKey)
                                .displayName(permissionKey)
                                .description(null)
                                .iconName(null)
                                .colorHex(null)
                                .active(true)
                                .createdByClubProfileId(ownerClubProfileId)
                                .build());

        clubPositionPermissionRepository.save(
                ClubPositionPermission.builder()
                        .clubPositionId(position.getClubPositionId())
                        .permissionKey(permissionKey)
                        .build());
        clubMemberPositionRepository.save(
                ClubMemberPosition.builder()
                        .clubMemberId(memberClubProfile.getClubMemberId())
                        .clubPositionId(position.getClubPositionId())
                        .assignedByClubProfileId(ownerClubProfileId)
                        .assignedAt(LocalDateTime.now())
                        .build());
    }

    private void markMemberInactive(Long clubProfileId) {
        ClubProfile clubProfile = clubProfileRepository.findById(clubProfileId).orElseThrow();
        ClubMember clubMember =
                clubMemberRepository.findById(clubProfile.getClubMemberId()).orElseThrow();

        clubMember.updateMembershipStatus("INACTIVE");
        clubMemberRepository.save(clubMember);
    }

    private Long findClubProfileId(Long clubId, String userKey) {
        Long profileId = profileUserRepository.findByUserKey(userKey).orElseThrow().getProfileId();
        Long clubMemberId =
                clubMemberRepository
                        .findByClubIdAndProfileId(clubId, profileId)
                        .orElseThrow()
                        .getClubMemberId();

        return clubProfileRepository
                .findByClubMemberId(clubMemberId)
                .orElseThrow()
                .getClubProfileId();
    }
}
