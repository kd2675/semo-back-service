package semo.back.service.feature.position.biz;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.beans.factory.annotation.Qualifier;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.todo.biz.ClubTodoService;
import semo.back.service.feature.profile.biz.PersonalSpaceService;
import semo.back.service.feature.attachment.biz.ResourceAttachmentPolicy;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:position_workspace;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:position_workspace;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.master.driver-class-name=org.h2.Driver",
            "database.datasource.pub.slave1.driver-class-name=org.h2.Driver",
            "logging.level.org.hibernate.SQL=WARN",
            "spring.jpa.show-sql=false"
        })
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PositionWorkspaceIntegrationTest {
    @Autowired ClubPositionWorkspaceService workspace;
    @Autowired semo.back.service.feature.document.biz.ClubDocumentService documents;
    @Autowired PositionActivitySourceResolver sources;
    @Autowired ClubPositionService positionService;
    @Autowired PositionActivityRecorder recorder;
    @Autowired ClubAccessResolver access;
    @Autowired ClubTodoService todoService;
    @Autowired semo.back.service.feature.notice.biz.ClubNoticeService notices;
    @Autowired ClubPositionPermissionRepository permissions;
    @Autowired PersonalSpaceService personal;
    @Autowired ResourceAttachmentPolicy attachments;
    @Autowired ClubRepository clubs;
    @Autowired ProfileUserRepository users;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubFeatureRepository features;
    @Autowired ClubPositionRepository positions;
    @Autowired ClubPositionFeatureGrantRepository grants;
    @Autowired ClubPositionActivityRepository activity;
    @Autowired TodoItemRepository todos;

    @Autowired
    @Qualifier("pubTransactionManager")
    PlatformTransactionManager transactions;

    private Long clubId, positionId, aliceId, bobId;
    private String owner, alice, bob;

    @BeforeEach
    void setup() {
        String suffix = UUID.randomUUID().toString();

        owner = "owner-" + suffix;
        alice = "alice-" + suffix;
        bob = "bob-" + suffix;
        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("직책 운영")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();
        member(owner, "OWNER");
        aliceId = member(alice, "MEMBER");
        bobId = member(bob, "MEMBER");

        for (String key : List.of("ROLE_MANAGEMENT", "TODO")) {
            features.saveAndFlush(
                    ClubFeature.builder()
                            .clubId(clubId)
                            .featureKey(key)
                            .enabled(true)
                            .sortOrder(0)
                            .build());
        }

        positionId =
                positions
                        .saveAndFlush(
                                ClubPosition.builder()
                                        .clubId(clubId)
                                        .positionCode("TREASURER")
                                        .displayName("총무")
                                        .description("매월 회비 마감과 자료 정리")
                                        .active(true)
                                        .build())
                        .getClubPositionId();
        assign(aliceId, List.of(positionId));
    }

    @Test
    void ownerUserScreen_doesNotExpandToOtherPositions() {
        assertThat(workspace.get(clubId, owner, null, null, null, "").positions()).isEmpty();
        assertThatThrownBy(() -> workspace.get(clubId, owner, positionId, null, null, ""))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(
                        workspace
                                .getAdmin(clubId, owner, positionId, null, null, "")
                                .selectedPositionId())
                .isEqualTo(positionId);
    }

    @Test
    void holderUserScreen_hasOnlyOwnWorkAndNoManagementAction() {
        createWork();

        var result = workspace.get(clubId, alice, positionId, null, null, "");

        assertThat(result.canManageWork()).isFalse();
        assertThat(result.work())
                .allSatisfy(
                        work ->
                                assertThat(work.targetPath())
                                        .startsWith("/clubs/" + clubId + "/more/todos"));
        assertThatThrownBy(() -> workspace.getAdmin(clubId, alice, positionId, null, null, ""))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void regularNoticeAction_automaticallyPersistsInRelevantRole() {
        features.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("NOTICE")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
        grants.saveAndFlush(
                ClubPositionFeatureGrant.builder()
                        .clubPositionId(positionId)
                        .featureKey("NOTICE")
                        .accessLevel("MANAGE")
                        .policyVersion(1)
                        .build());
        permissions.saveAndFlush(
                ClubPositionPermission.builder()
                        .clubPositionId(positionId)
                        .permissionKey("NOTICE_CREATE")
                        .build());
        notices.createNotice(
                clubId,
                alice,
                new semo.back.service.feature.notice.vo.UpsertClubNoticeRequest(
                        "월 회비 안내",
                        "이번 달 납부 기준입니다",
                        null,
                        null,
                        null,
                        null,
                        false,
                        false,
                        false,
                        false,
                        false));
        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));

        assertThat(workspace.get(clubId, bob, positionId, null, null, "").activities())
                .anySatisfy(
                        event -> {
                            assertThat(event.actorName()).isEqualTo(alice);
                            assertThat(event.detail()).contains("월 회비 안내");
                            assertThat(event.action()).isEqualTo("createNotice");
                        });
    }

    @Test
    void disabledFeature_hidesFormerFeatureActivity() {
        var activation =
                features.saveAndFlush(
                        ClubFeature.builder()
                                .clubId(clubId)
                                .featureKey("NOTICE")
                                .enabled(true)
                                .sortOrder(0)
                                .build());

        grants.saveAndFlush(
                ClubPositionFeatureGrant.builder()
                        .clubPositionId(positionId)
                        .featureKey("NOTICE")
                        .accessLevel("MANAGE")
                        .policyVersion(1)
                        .build());
        recorder.append(
                clubId,
                positionId,
                null,
                aliceId,
                alice,
                "총무",
                "NOTICE",
                "CREATE",
                "공지관리",
                "과거 공지",
                null,
                LocalDateTime.now());
        features.delete(activation);

        assertThat(workspace.get(clubId, alice, positionId, null, null, "").activities())
                .noneMatch(event -> event.detail().equals("과거 공지"));
    }

    @Test
    void assignment_withoutHandoverFeature_opensRoleAndHistoryImmediately() {
        assertThat(workspace.get(clubId, alice, positionId, null, null, "").periods())
                .singleElement()
                .satisfies(
                        period -> {
                            assertThat(period.name()).isEqualTo(alice);
                            assertThat(period.endedAt()).isNull();
                        });
    }

    @Test
    void successor_receivesSameUnfinishedTaskWithoutManualHandover() {
        Long task = createWork();

        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));

        assertThat(todoService.getTodos(clubId, bob).myTodos())
                .anySatisfy(
                        todo -> {
                            assertThat(todo.todoItemId()).isEqualTo(task);
                            assertThat(todo.canComplete()).isTrue();
                        });
    }

    @Test
    void administrator_canProgressAndCompletePositionTaskWithoutIndividualAssignment() {
        Long task = createWork();

        todoService.updateTodoStatus(
                clubId,
                task,
                owner,
                new semo.back.service.feature.todo.vo.UpdateTodoStatusRequest("IN_PROGRESS"));
        todoService.updateTodoStatus(
                clubId,
                task,
                owner,
                new semo.back.service.feature.todo.vo.UpdateTodoStatusRequest("COMPLETED"));

        assertThat(todos.findById(task))
                .get()
                .satisfies(
                        todo -> {
                            assertThat(todo.getStatusCode()).isEqualTo("COMPLETED");
                            assertThat(todo.getResponsiblePositionId()).isEqualTo(positionId);
                        });
        assertThat(workspace.get(clubId, alice, positionId, null, null, "").activities())
                .anySatisfy(
                        event -> {
                            assertThat(event.actorName()).isEqualTo(owner);
                            assertThat(event.detail()).contains("완료");
                        });
    }

    @Test
    void successor_homeActionsIncludesRoleTask() {
        Long task = createWork();

        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));

        assertThat(personal.getNextActions(bob))
                .extracting(PersonalSpaceService.NextAction::id)
                .contains(task);
    }

    @Test
    void formerHolder_cannotCompleteRoleTaskAfterReplacement() {
        Long task = createWork();

        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));

        assertThatThrownBy(() -> todoService.completeTodo(clubId, task, alice))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void successor_completionKeepsRoleBindingAndAppendsActualActor() {
        Long task = createWork();

        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));
        todoService.completeTodo(clubId, task, bob);

        assertThat(todos.findById(task))
                .get()
                .satisfies(
                        todo -> {
                            assertThat(todo.getResponsiblePositionId()).isEqualTo(positionId);
                            assertThat(todo.getCompletedByClubProfileId()).isEqualTo(bobId);
                        });
        assertThat(workspace.get(clubId, bob, positionId, null, null, "").activities())
                .anySatisfy(
                        event -> {
                            assertThat(event.actorName()).isEqualTo(bob);
                            assertThat(event.action()).isEqualTo("completeTodo");
                        });
    }

    @Test
    void predecessorActivity_survivesReplacementAndProfileRename() {
        Long first = createWork();

        todoService.completeTodo(clubId, first, alice);

        var profile = profiles.findById(aliceId).orElseThrow();

        // Renaming through the existing profile entity must not rewrite the saved event.
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            var entity = profiles.findById(aliceId).orElseThrow();

                            try {
                                var field = ClubProfile.class.getDeclaredField("displayName");

                                field.setAccessible(true);
                                field.set(entity, "변경된 이름");
                            } catch (ReflectiveOperationException error) {
                                throw new IllegalStateException(error);
                            }
                        });
        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));

        assertThat(workspace.get(clubId, bob, positionId, null, null, "").activities())
                .filteredOn(event -> event.action().equals("completeTodo"))
                .extracting(ClubPositionWorkspaceService.Activity::actorName)
                .containsExactly(alice);
    }

    @Test
    void privateTask_notAssignedToPosition_doesNotBecomeSuccessorWork() {
        var task =
                todos.saveAndFlush(
                        TodoItem.builder()
                                .clubId(clubId)
                                .createdByClubProfileId(aliceId)
                                .assignedClubProfileId(aliceId)
                                .todoType("OPERATIONS")
                                .assignmentMode("DIRECT_ASSIGN")
                                .statusCode("OPEN")
                                .title("개인 업무")
                                .build());

        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));

        assertThat(todoService.getTodos(clubId, bob).myTodos())
                .noneMatch(todo -> todo.todoItemId().equals(task.getTodoItemId()));
    }

    @Test
    void roleTaskAttachments_followCurrentHolder() {
        Long task = createWork();

        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));

        assertThatCode(
                        () ->
                                attachments.requireCanView(
                                        access.requireActiveMember(clubId, bob), "TODO_ITEM", task))
                .doesNotThrowAnyException();
    }

    @Test
    void formerHolder_cannotReadRoleHistory() {
        createWork();
        assign(aliceId, List.of());

        assertThatThrownBy(() -> workspace.get(clubId, alice, positionId, null, null, ""))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void failedAction_doesNotAppendCompletedActivity() {
        Long task = createWork();
        long count = activity.count();

        assertThatThrownBy(() -> todoService.completeTodo(clubId, task, bob))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(activity.count()).isEqualTo(count);
    }

    @Test
    void rolledBackTransaction_discardsItsPositionActivity() {
        long count = activity.count();

        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        tx -> {
                            recorder.append(
                                    clubId,
                                    positionId,
                                    null,
                                    aliceId,
                                    alice,
                                    "총무",
                                    "TODO",
                                    "TEST",
                                    "테스트",
                                    "롤백 대상",
                                    null,
                                    LocalDateTime.now());
                            tx.setRollbackOnly();
                        });

        assertThat(activity.count()).isEqualTo(count);
    }

    @Test
    void unrelatedPosition_doesNotReceiveExplicitRoleTaskAction() {
        var other =
                positions.saveAndFlush(
                        ClubPosition.builder()
                                .clubId(clubId)
                                .positionCode("SECRETARY")
                                .displayName("서기")
                                .active(true)
                                .build());

        grants.saveAndFlush(
                ClubPositionFeatureGrant.builder()
                        .clubPositionId(other.getClubPositionId())
                        .featureKey("TODO")
                        .accessLevel("MANAGE")
                        .policyVersion(1)
                        .build());
        assign(aliceId, List.of(positionId, other.getClubPositionId()));

        Long task = createWork();

        todoService.completeTodo(clubId, task, alice);

        assertThat(
                        workspace
                                .get(clubId, alice, other.getClubPositionId(), null, null, "")
                                .activities())
                .noneMatch(event -> "completeTodo".equals(event.action()));
    }

    @Test
    void roleTaskCreation_doesNotRecordASeparatePersonalAssignmentOnCreatorsOtherPosition() {
        var other =
                positions.saveAndFlush(
                        ClubPosition.builder()
                                .clubId(clubId)
                                .positionCode("CHAIR")
                                .displayName("회장")
                                .active(true)
                                .build());

        grants.saveAndFlush(
                ClubPositionFeatureGrant.builder()
                        .clubPositionId(other.getClubPositionId())
                        .featureKey("TODO")
                        .accessLevel("MANAGE")
                        .policyVersion(1)
                        .build());
        assign(
                access.requireAdmin(clubId, owner).clubProfile().getClubProfileId(),
                List.of(other.getClubPositionId()));
        createWork();

        assertThat(
                        workspace
                                .getAdmin(clubId, owner, other.getClubPositionId(), null, null, "")
                                .activities())
                .noneMatch(event -> "createPositionTodo".equals(event.action()));
    }

    @Test
    void completedExample_successorCanReadOriginalAndCannotCompleteItAgain() {
        Long task = createWork();

        todoService.completeTodo(clubId, task, alice);
        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));

        assertThat(workspace.history(clubId, bob, positionId, null, false).items())
                .extracting(ClubPositionWorkspaceService.Example::id)
                .contains(task);
        assertThat(workspace.workDetail(clubId, bob, positionId, task, false).canComplete())
                .isFalse();
        assertThat(workspace.get(clubId, bob, positionId, null, null, "").activities())
                .anySatisfy(
                        event -> {
                            assertThat(event.action()).isEqualTo("completeTodo");
                            assertThat(event.targetPath())
                                    .endsWith("positionId=" + positionId + "&todoId=" + task);
                        });
    }

    @Test
    void historicalExample_isAvailableEvenWithMoreThanThirtyPendingTasks() {
        Long task = createWork();

        todoService.completeTodo(clubId, task, alice);

        for (int i = 0; i < 31; i++) {
            createWork();
        }

        assertThat(workspace.history(clubId, alice, positionId, null, false).items())
                .extracting(ClubPositionWorkspaceService.Example::id)
                .contains(task);
        assertThat(workspace.get(clubId, alice, positionId, null, null, "").work())
                .noneMatch(item -> item.id().equals(task));
    }

    @Test
    void formerHolder_cannotOpenDirectHistoryOrOriginalUrls() {
        Long task = createWork();

        assign(aliceId, List.of());

        assertThatThrownBy(() -> workspace.history(clubId, alice, positionId, null, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> workspace.workDetail(clubId, alice, positionId, task, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void unrelatedTask_cannotBeOpenedThroughPositionOriginal() {
        var task =
                todos.saveAndFlush(
                        TodoItem.builder()
                                .clubId(clubId)
                                .createdByClubProfileId(bobId)
                                .assignedClubProfileId(bobId)
                                .todoType("OPERATIONS")
                                .assignmentMode("DIRECT_ASSIGN")
                                .statusCode("OPEN")
                                .title("다른 사람의 업무")
                                .build());

        assertThatThrownBy(
                        () ->
                                workspace.workDetail(
                                        clubId, alice, positionId, task.getTodoItemId(), false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void normalEditor_positionAssignmentKeepsRecurrenceAndCurrentHolder() {
        var request =
                new semo.back.service.feature.todo.vo.CreateClubTodoRequest(
                        "정기 마감",
                        "이전 자료와 대조",
                        "OPERATIONS",
                        "DIRECT_ASSIGN",
                        null,
                        "2027-01-31T18:00:00",
                        List.of(),
                        "HIGH",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "MONTHLY",
                        1,
                        null,
                        positionId);
        var created = todoService.createTodo(clubId, owner, request);

        assertThat(created.responsiblePositionId()).isEqualTo(positionId);
        assertThat(created.recurrenceFrequency()).isEqualTo("MONTHLY");

        assign(aliceId, List.of());
        assign(bobId, List.of(positionId));

        assertThat(
                        workspace
                                .workDetail(clubId, bob, positionId, created.todoItemId(), false)
                                .canComplete())
                .isTrue();
    }

    @Test
    void normalEditor_memberAndPositionAssignmentTogetherIsRejected() {
        var request =
                new semo.back.service.feature.todo.vo.CreateClubTodoRequest(
                        "마감",
                        null,
                        "OPERATIONS",
                        "DIRECT_ASSIGN",
                        aliceId,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        positionId);

        assertThatThrownBy(() -> todoService.createTodo(clubId, owner, request))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void normalEditor_plainHolderCannotCreateOperationalTasks() {
        var request =
                new semo.back.service.feature.todo.vo.CreateClubTodoRequest(
                        "마감",
                        null,
                        "OPERATIONS",
                        "DIRECT_ASSIGN",
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        positionId);

        assertThatThrownBy(() -> todoService.createTodo(clubId, alice, request))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void documentPublishedSource_keepsExactVersionAfterLaterPublication() {
        features.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("DOCUMENT_LIBRARY")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
        grants.saveAndFlush(
                ClubPositionFeatureGrant.builder()
                        .clubPositionId(positionId)
                        .featureKey("DOCUMENT_LIBRARY")
                        .accessLevel("MANAGE")
                        .policyVersion(1)
                        .build());
        assign(
                access.requireAdmin(clubId, owner).clubProfile().getClubProfileId(),
                List.of(positionId));

        var draft =
                documents.create(
                        clubId,
                        owner,
                        new semo.back.service.feature.document.vo.DocumentDtos.DraftRequest(
                                "정산 방법", "첫 번째 방법", null, null));
        var v1 =
                documents.publish(
                        clubId,
                        owner,
                        draft.documentId(),
                        new semo.back.service.feature.document.vo.DocumentDtos.ActionRequest(
                                draft.revision()));
        var edited =
                documents.edit(
                        clubId,
                        owner,
                        draft.documentId(),
                        new semo.back.service.feature.document.vo.DocumentDtos.DraftRequest(
                                "정산 방법 개정", "두 번째 방법", null, v1.revision()));

        documents.publish(
                clubId,
                owner,
                draft.documentId(),
                new semo.back.service.feature.document.vo.DocumentDtos.ActionRequest(
                        edited.revision()));

        assertThat(workspace.get(clubId, alice, positionId, null, null, "").activities())
                .anySatisfy(
                        event -> {
                            assertThat(event.sourceLabel()).isEqualTo("당시 발행본 v1");
                            assertThat(event.targetPath())
                                    .endsWith("/documents/" + draft.documentId() + "?version=1");
                        });
        assertThat(documents.version(clubId, alice, draft.documentId(), false, 1).content())
                .isEqualTo("첫 번째 방법");
    }

    @Test
    void archivedDocument_hidesMemberSourceWithoutBreakingTimeline() {
        features.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("DOCUMENT_LIBRARY")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        var draft =
                documents.create(
                        clubId,
                        owner,
                        new semo.back.service.feature.document.vo.DocumentDtos.DraftRequest(
                                "보관 자료", "내용", null, null));

        documents.archive(
                clubId,
                owner,
                draft.documentId(),
                new semo.back.service.feature.document.vo.DocumentDtos.ActionRequest(
                        draft.revision()));

        assertThat(
                        sources.resolve(
                                access.requireActiveMember(clubId, alice),
                                positionId,
                                "DOCUMENT",
                                draft.documentId(),
                                null,
                                false))
                .isNull();
    }

    @Test
    void oldUnknownOrigin_remainsUnlinkedInsteadOfGuessingIdFromText() {
        recorder.append(
                clubId,
                positionId,
                null,
                aliceId,
                alice,
                "총무",
                "TODO",
                "OLD",
                "할 일관리",
                "업무 #123",
                null,
                LocalDateTime.now());

        assertThat(workspace.get(clubId, alice, positionId, null, null, "").activities())
                .filteredOn(event -> event.action().equals("OLD"))
                .allSatisfy(event -> assertThat(event.targetPath()).isNull());
    }

    private Long createWork() {
        return workspace.createWork(
                clubId,
                owner,
                positionId,
                new ClubPositionWorkspaceService.WorkRequest("월말 마감", "수납을 확인하고 정산합니다", null));
    }

    private void assign(Long profileId, List<Long> ids) {
        var profile = profiles.findById(profileId).orElseThrow();

        positionService.replaceMemberPositions(
                access.requireAdmin(clubId, owner),
                members.findById(profile.getClubMemberId()).orElseThrow(),
                ids);
    }

    private Long member(String key, String role) {
        var user = users.saveAndFlush(ProfileUser.builder().userKey(key).displayName(key).build());
        var member =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(user.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        return profiles.saveAndFlush(
                        ClubProfile.builder()
                                .clubMemberId(member.getClubMemberId())
                                .displayName(key)
                                .build())
                .getClubProfileId();
    }
}
