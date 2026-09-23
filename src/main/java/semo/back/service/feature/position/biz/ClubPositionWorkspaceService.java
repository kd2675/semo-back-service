package semo.back.service.feature.position.biz;

import java.time.LocalDateTime;
import java.util.*;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubPosition;
import semo.back.service.database.pub.entity.TodoItem;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.todo.biz.ClubTodoService;
import semo.back.service.feature.todo.biz.policy.ClubTodoPermissionService;
import semo.back.service.feature.todo.vo.CreateClubTodoRequest;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubPositionWorkspaceService {
    private final ClubAccessResolver accessResolver;
    private final ClubPositionRepository positions;
    private final ClubMemberPositionRepository assignments;
    private final ClubMemberPositionHistoryRepository histories;
    private final ClubProfileRepository profiles;
    private final ClubPositionFeatureGrantRepository grants;
    private final ClubPositionActivityRepository activities;
    private final TodoItemRepository todos;
    private final ClubRepository clubs;
    private final ClubFeatureService features;
    private final ClubTodoPermissionService todoPermissions;
    private final ClubTodoService todoService;
    private final PositionActivitySourceResolver sources;
    private final semo.back.service.feature.todo.biz.policy.ClubTodoAssignmentPolicy
            todoAssignments;

    public record Position(
            Long id, String name, String description, boolean mine, boolean active) {}

    public record Period(
            Long id,
            Long memberProfileId,
            String name,
            boolean namePreserved,
            LocalDateTime startedAt,
            LocalDateTime endedAt) {}

    public record Activity(
            Long id,
            Long actorId,
            String actorName,
            String actorMode,
            String positionName,
            String subject,
            String action,
            String detail,
            LocalDateTime occurredAt,
            String targetPath,
            String sourceLabel) {}

    public record Work(
            Long id,
            String title,
            String description,
            String status,
            LocalDateTime dueAt,
            String targetPath) {}

    public record Workspace(
            List<Position> positions,
            Long selectedPositionId,
            List<Period> periods,
            List<Activity> activities,
            Long nextCursor,
            List<Work> work,
            boolean hasMoreWork,
            boolean canManageWork,
            boolean admin,
            boolean workEnabled) {}

    public record Example(
            Long id,
            String title,
            String description,
            LocalDateTime completedAt,
            String targetPath) {}

    public record WorkPage(List<Example> items, Long nextCursor) {}

    public record WorkDetail(
            Long id,
            String title,
            String description,
            String status,
            LocalDateTime dueAt,
            LocalDateTime completedAt,
            boolean canComplete,
            boolean admin,
            List<PositionActivitySourceResolver.Source> references) {}

    public record WorkRequest(
            @NotBlank @Size(max = 150) String title,
            @Size(max = 2000) String description,
            String dueAt) {}

    public Workspace get(
            Long clubId,
            String userKey,
            Long positionId,
            Long beforeId,
            Long actorId,
            String query) {
        return buildWorkspace(clubId, userKey, positionId, beforeId, actorId, query, false);
    }

    public Workspace getAdmin(
            Long clubId,
            String userKey,
            Long positionId,
            Long beforeId,
            Long actorId,
            String query) {
        accessResolver.requireAdmin(clubId, userKey);

        return buildWorkspace(clubId, userKey, positionId, beforeId, actorId, query, true);
    }

    /**
     * 직책의 담당 기간·활동 이력·미완료 업무를 한 작업 화면으로 구성한다.
     *
     * 처리 규칙: 회원은 현재 맡은 활성 직책만 조회하고, 과거 활동도 해당 직책의 현재 활성 기능 범위로 제한한다.
     *
     * 주의: 기록에서 원본으로 가는 링크는 원본의 현재 접근 권한을 다시 확인해 제공한다.
     */
    private Workspace buildWorkspace(
            Long clubId,
            String userKey,
            Long positionId,
            Long beforeId,
            Long actorId,
            String query,
            boolean adminMode) {
        var access = accessResolver.requireActiveMember(clubId, userKey);
        var mine =
                assignments.findByClubMemberId(access.membership().getClubMemberId()).stream()
                        .map(a -> a.getClubPositionId())
                        .toList();
        var visible =
                positions.findByClubIdOrderByDisplayNameAscClubPositionIdAsc(clubId).stream()
                        .filter(
                                p ->
                                        adminMode
                                                || (p.isActive()
                                                        && mine.contains(p.getClubPositionId())))
                        .toList();
        var options =
                visible.stream()
                        .map(
                                p ->
                                        new Position(
                                                p.getClubPositionId(),
                                                p.getDisplayName(),
                                                p.getDescription(),
                                                mine.contains(p.getClubPositionId()),
                                                p.isActive()))
                        .toList();
        Long selected =
                positionId != null
                        ? positionId
                        : visible.stream()
                                .filter(p -> mine.contains(p.getClubPositionId()))
                                .findFirst()
                                .or(() -> visible.stream().findFirst())
                                .map(ClubPosition::getClubPositionId)
                                .orElse(null);

        if (selected == null) {
            return new Workspace(
                    options,
                    null,
                    List.of(),
                    List.of(),
                    null,
                    List.of(),
                    false,
                    false,
                    adminMode,
                    features.isFeatureEnabled(clubId, "TODO"));
        }

        var position = requirePosition(access, selected);

        if (!adminMode && (!position.isActive() || !mine.contains(selected))) {
            throw new SemoException.ForbiddenException("사용자 화면에서는 현재 맡은 직책만 볼 수 있습니다.");
        }
        if (beforeId != null && beforeId <= 0) {
            throw new SemoException.ValidationException("올바른 기록 위치를 선택해주세요.");
        }

        String search = query == null ? "" : query.trim();

        if (search.length() > 100) {
            throw new SemoException.ValidationException("검색어는 100자 이내로 입력해주세요.");
        }

        Set<String> allowedFeatures = new HashSet<>();

        allowedFeatures.add("ROLE_MANAGEMENT");

        if (features.isFeatureEnabled(clubId, "TODO")) {
            allowedFeatures.add("TODO");
        }

        for (var grant : grants.findByClubPositionId(selected)) {
            if (!"NONE".equals(grant.getAccessLevel())
                    && features.isFeatureEnabled(clubId, grant.getFeatureKey())) {
                allowedFeatures.add(grant.getFeatureKey());
            }
        }

        // 과거 활동도 현재 직책에 허용된 기능 범위로 제한해 권한 해제 뒤의 정보 노출을 막는다.
        var slice =
                activities.feed(
                        clubId,
                        selected,
                        allowedFeatures,
                        beforeId,
                        actorId,
                        search,
                        PageRequest.of(0, 20));
        var events =
                slice.getContent().stream()
                        .map(
                                a -> {
                                    var source = sources.resolve(access, selected, a, adminMode);

                                    return new Activity(
                                            a.getClubPositionActivityId(),
                                            a.getActorClubProfileId(),
                                            a.getActorName(),
                                            a.getActorMode(),
                                            a.getPositionName(),
                                            a.getSubject(),
                                            a.getActionCode(),
                                            a.getDetailText(),
                                            a.getOccurredAt(),
                                            source == null ? null : source.targetPath(),
                                            source == null ? null : source.label());
                                })
                        .toList();
        var periods =
                histories.findPositionPeriods(clubId, selected, PageRequest.of(0, 30)).stream()
                        .map(
                                h ->
                                        new Period(
                                                h.getClubMemberPositionHistoryId(),
                                                h.getClubProfileId(),
                                                h.getMemberNameSnapshot() == null
                                                        ? "당시 이름 미보존"
                                                        : h.getMemberNameSnapshot(),
                                                h.getMemberNameSnapshot() != null,
                                                h.getStartedAt(),
                                                h.getEndedAt()))
                        .toList();
        var work =
                features.isFeatureEnabled(clubId, "TODO")
                        ? todos.findPositionPending(clubId, selected, PageRequest.of(0, 31))
                        : List.<TodoItem>of();

        return new Workspace(
                options,
                selected,
                periods,
                events,
                slice.hasNext() ? events.getLast().id() : null,
                work.stream()
                        .limit(30)
                        .map(
                                t ->
                                        new Work(
                                                t.getTodoItemId(),
                                                t.getTitle(),
                                                t.getDescription(),
                                                t.getStatusCode(),
                                                t.getDueAt(),
                                                "/clubs/"
                                                        + clubId
                                                        + (adminMode
                                                                ? "/admin/more/todos#todo-"
                                                                : "/more/todos#todo-")
                                                        + t.getTodoItemId()))
                        .toList(),
                work.size() > 30,
                adminMode
                        && position.isActive()
                        && features.isFeatureEnabled(clubId, "TODO")
                        && todoPermissions.canCreateTodo(access)
                        && todoPermissions.canAssignTodo(access),
                adminMode,
                features.isFeatureEnabled(clubId, "TODO"));
    }

    public WorkPage history(
            Long clubId, String userKey, Long positionId, Long beforeId, boolean admin) {
        requireWorkspacePosition(clubId, userKey, positionId, admin);

        features.requireFeatureEnabled(clubId, "TODO", "직책 업무");

        if (beforeId != null && beforeId <= 0) {
            throw new SemoException.ValidationException("올바른 업무 위치를 선택해주세요.");
        }

        var items = todos.findPositionExamples(clubId, positionId, beforeId, PageRequest.of(0, 21));
        var page =
                items.stream()
                        .limit(20)
                        .map(
                                t ->
                                        new Example(
                                                t.getTodoItemId(),
                                                t.getTitle(),
                                                t.getDescription(),
                                                t.getCompletedAt(),
                                                "/clubs/"
                                                        + clubId
                                                        + (admin
                                                                ? "/admin/more/roles/activity"
                                                                : "/more/roles")
                                                        + "?positionId="
                                                        + positionId
                                                        + "&todoId="
                                                        + t.getTodoItemId()))
                        .toList();

        return new WorkPage(page, items.size() > 20 ? page.getLast().id() : null);
    }

    /**
     * 선택한 직책에 속한 업무와 관련 결정의 접근 가능한 상세를 반환한다.
     *
     * 처리 규칙: 직책 열람 자격과 업무의 모임·담당 직책을 확인하며 상태 변경 가능 여부는 운영 권한 또는 실제 담당 여부로 계산한다.
     */
    public WorkDetail workDetail(
            Long clubId, String userKey, Long positionId, Long todoId, boolean admin) {
        var access = requireWorkspacePosition(clubId, userKey, positionId, admin);

        features.requireFeatureEnabled(clubId, "TODO", "직책 업무");

        var todo =
                todos.findByTodoItemIdAndClubId(todoId, clubId)
                        .filter(item -> positionId.equals(item.getResponsiblePositionId()))
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "직책 업무", "todoId", todoId));
        var references = new ArrayList<PositionActivitySourceResolver.Source>();
        var decision =
                sources.resolve(
                        access,
                        positionId,
                        "DECISION",
                        todo.getLinkedDecisionRecordId(),
                        null,
                        admin);

        if (decision != null) {
            references.add(decision);
        }

        boolean open = Set.of("OPEN", "IN_PROGRESS").contains(todo.getStatusCode());

        return new WorkDetail(
                todoId,
                todo.getTitle(),
                todo.getDescription(),
                todo.getStatusCode(),
                todo.getDueAt(),
                todo.getCompletedAt(),
                open
                        && (admin
                                ? todoPermissions.canManageStatus(access)
                                : todoAssignments.isAssignee(
                                        todo, access.clubProfile().getClubProfileId())),
                admin,
                references);
    }

    private ClubAccessResolver.ClubAccess requireWorkspacePosition(
            Long clubId, String userKey, Long positionId, boolean admin) {
        var access =
                admin
                        ? accessResolver.requireAdmin(clubId, userKey)
                        : accessResolver.requireActiveMember(clubId, userKey);
        var position = requirePosition(access, positionId);

        if (!admin
                && (!position.isActive()
                        || !assignments.holdsPosition(
                                clubId, positionId, access.clubProfile().getClubProfileId()))) {
            throw new SemoException.ForbiddenException("현재 맡은 직책의 업무만 볼 수 있습니다.");
        }

        return access;
    }

    /**
     * 직책을 담당 주체로 하는 업무를 기존 할 일 생성 경로로 등록한다.
     *
     * 처리 규칙: 모임 잠금 아래 활성 직책과 생성·배정 권한을 검사하고 공용 업무 명령에 위임해 반복·검증 규칙을 공유한다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public Long createWork(Long clubId, String userKey, Long positionId, WorkRequest request) {
        clubs.findForUpdate(clubId)
                .orElseThrow(
                        () -> new SemoException.ResourceNotFoundException("모임", "clubId", clubId));

        var access = accessResolver.requireActiveMember(clubId, userKey);
        var position = requirePosition(access, positionId);

        if (!position.isActive()
                || !todoPermissions.canCreateTodo(access)
                || !todoPermissions.canAssignTodo(access)) {
            throw new SemoException.ForbiddenException("직책 업무를 등록할 권한이 없습니다.");
        }

        // 기존 업무 생성 경로를 사용해야 반복·배정·기능 활성 검증이 직책 화면에서도 동일하게 적용된다.
        var created =
                todoService.createPositionTodo(
                        clubId,
                        userKey,
                        new CreateClubTodoRequest(
                                request.title(),
                                request.description(),
                                "OPERATIONS",
                                "DIRECT_ASSIGN",
                                null,
                                request.dueAt()),
                        position);

        return created.todoItemId();
    }

    private ClubPosition requirePosition(ClubAccessResolver.ClubAccess access, Long positionId) {
        var position =
                positions
                        .findByClubPositionIdAndClubId(positionId, access.club().getClubId())
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "직책", "positionId", positionId));

        if (!access.isAdmin()
                && (!position.isActive()
                        || !assignments.holdsPosition(
                                access.club().getClubId(),
                                positionId,
                                access.clubProfile().getClubProfileId()))) {
            throw new SemoException.ForbiddenException("현재 맡은 직책의 기록만 볼 수 있습니다.");
        }

        return position;
    }
}
