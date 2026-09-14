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
    public record Position(Long id, String name, String description, boolean mine, boolean active) {}
    public record Period(Long id, Long memberProfileId, String name, boolean namePreserved, LocalDateTime startedAt, LocalDateTime endedAt) {}
    public record Activity(Long id, Long actorId, String actorName, String positionName, String subject, String action, String detail, LocalDateTime occurredAt, String targetPath) {}
    public record Work(Long id, String title, String description, String status, LocalDateTime dueAt, String targetPath) {}
    public record Workspace(List<Position> positions, Long selectedPositionId, List<Period> periods, List<Activity> activities,
            Long nextCursor, List<Work> work, boolean hasMoreWork, boolean canManageWork, boolean admin) {}
    public record WorkRequest(@NotBlank @Size(max = 150) String title, @Size(max = 2000) String description, String dueAt) {}

    public Workspace get(Long clubId, String userKey, Long positionId, Long beforeId, Long actorId, String query) {
        var access = accessResolver.requireActiveMember(clubId, userKey);
        var mine = assignments.findByClubMemberId(access.membership().getClubMemberId()).stream().map(a -> a.getClubPositionId()).toList();
        var visible = positions.findByClubIdOrderByDisplayNameAscClubPositionIdAsc(clubId).stream()
                .filter(p -> access.isAdmin() || (p.isActive() && mine.contains(p.getClubPositionId()))).toList();
        var options = visible.stream().map(p -> new Position(p.getClubPositionId(), p.getDisplayName(), p.getDescription(), mine.contains(p.getClubPositionId()), p.isActive())).toList();
        Long selected = positionId != null ? positionId : visible.stream().filter(p -> mine.contains(p.getClubPositionId())).findFirst().or(() -> visible.stream().findFirst()).map(ClubPosition::getClubPositionId).orElse(null);
        if (selected == null) return new Workspace(options, null, List.of(), List.of(), null, List.of(), false, false, access.isAdmin());
        var position = requirePosition(access, selected);
        if (beforeId != null && beforeId <= 0) throw new SemoException.ValidationException("올바른 기록 위치를 선택해주세요.");
        String search = query == null ? "" : query.trim();
        if (search.length() > 100) throw new SemoException.ValidationException("검색어는 100자 이내로 입력해주세요.");
        Set<String> allowedFeatures = new HashSet<>();
        allowedFeatures.add("ROLE_MANAGEMENT");
        if (features.isFeatureEnabled(clubId, "TODO")) allowedFeatures.add("TODO");
        for (var grant : grants.findByClubPositionId(selected)) {
            if (!"NONE".equals(grant.getAccessLevel()) && features.isFeatureEnabled(clubId, grant.getFeatureKey())) allowedFeatures.add(grant.getFeatureKey());
        }
        // Only the position's current operational scope is readable, including historical events.
        var slice = activities.feed(clubId, selected, allowedFeatures, beforeId, actorId, search, PageRequest.of(0, 20));
        var events = slice.getContent().stream().map(a -> new Activity(a.getClubPositionActivityId(), a.getActorClubProfileId(), a.getActorName(), a.getPositionName(),
                a.getSubject(), a.getActionCode(), a.getDetailText(), a.getOccurredAt(), null)).toList();
        var periods = histories.findPositionPeriods(clubId, selected, PageRequest.of(0, 30)).stream().map(h -> new Period(h.getClubMemberPositionHistoryId(), h.getClubProfileId(),
                h.getMemberNameSnapshot() == null ? "당시 이름 미보존" : h.getMemberNameSnapshot(), h.getMemberNameSnapshot() != null, h.getStartedAt(), h.getEndedAt())).toList();
        var work = features.isFeatureEnabled(clubId, "TODO") ? todos.findPositionWork(clubId, selected, PageRequest.of(0, 31)) : List.<TodoItem>of();
        return new Workspace(options, selected, periods, events, slice.hasNext() ? events.getLast().id() : null,
                work.stream().limit(30).map(t -> new Work(t.getTodoItemId(), t.getTitle(), t.getDescription(), t.getStatusCode(), t.getDueAt(),
                        "/clubs/" + clubId + (mine.contains(selected) ? "/more/todos#todo-" : "/admin/more/todos#todo-") + t.getTodoItemId())).toList(), work.size() > 30,
                position.isActive() && features.isFeatureEnabled(clubId, "TODO") && todoPermissions.canCreateTodo(access) && todoPermissions.canAssignTodo(access), access.isAdmin());
    }

    @Transactional(transactionManager = "pubTransactionManager")
    public Long createWork(Long clubId, String userKey, Long positionId, WorkRequest request) {
        clubs.findForUpdate(clubId).orElseThrow(() -> new SemoException.ResourceNotFoundException("모임", "clubId", clubId));
        var access = accessResolver.requireActiveMember(clubId, userKey);
        var position = requirePosition(access, positionId);
        if (!position.isActive() || !todoPermissions.canCreateTodo(access) || !todoPermissions.canAssignTodo(access)) {
            throw new SemoException.ForbiddenException("직책 업무를 등록할 권한이 없습니다.");
        }
        // Use the original task command so recurrence, validation and feature boundaries stay shared.
        var created = todoService.createPositionTodo(clubId, userKey,
                new CreateClubTodoRequest(request.title(), request.description(), "OPERATIONS", "DIRECT_ASSIGN", null, request.dueAt()), position);
        return created.todoItemId();
    }
    private ClubPosition requirePosition(ClubAccessResolver.ClubAccess access, Long positionId) {
        var position = positions.findByClubPositionIdAndClubId(positionId, access.club().getClubId())
                .orElseThrow(() -> new SemoException.ResourceNotFoundException("직책", "positionId", positionId));
        if (!access.isAdmin() && (!position.isActive() || !assignments.holdsPosition(access.club().getClubId(), positionId, access.clubProfile().getClubProfileId()))) {
            throw new SemoException.ForbiddenException("현재 맡은 직책의 기록만 볼 수 있습니다.");
        }
        return position;
    }
}
