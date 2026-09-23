package semo.back.service.feature.attachment.biz;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubFeedback;
import semo.back.service.database.pub.entity.ClubHandoverNote;
import semo.back.service.database.pub.entity.DecisionRecord;
import semo.back.service.database.pub.entity.FinanceRequest;
import semo.back.service.database.pub.entity.FinanceExpense;
import semo.back.service.database.pub.entity.ResourceAttachment;
import semo.back.service.database.pub.entity.TodoItem;
import semo.back.service.database.pub.repository.ClubFeedbackRepository;
import semo.back.service.database.pub.repository.ClubHandoverNoteRepository;
import semo.back.service.database.pub.repository.DecisionRecordRepository;
import semo.back.service.database.pub.repository.FinanceRequestRepository;
import semo.back.service.database.pub.repository.FinanceExpenseRepository;
import semo.back.service.database.pub.repository.TodoItemRepository;
import semo.back.service.database.pub.repository.TodoItemAssigneeRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.decision.biz.ClubDecisionService;
import semo.back.service.feature.finance.biz.policy.ClubFinancePermissionService;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;
import semo.back.service.feature.todo.biz.policy.ClubTodoPermissionService;

@Component
@RequiredArgsConstructor
public class ResourceAttachmentPolicy {
    private final semo.back.service.feature.marketplace.biz.MarketAccessPolicy marketPolicy;
    private final semo.back.service.database.pub.repository.MarketItemRepository marketItems;

    public static final String RESOURCE_TODO_ITEM = "TODO_ITEM";
    public static final String RESOURCE_FINANCE_REQUEST = "FINANCE_REQUEST";
    public static final String RESOURCE_FINANCE_EXPENSE = "FINANCE_EXPENSE";
    public static final String RESOURCE_FEEDBACK = "FEEDBACK";
    public static final String RESOURCE_HANDOVER_NOTE = "HANDOVER_NOTE";
    public static final String RESOURCE_DECISION_RECORD = "DECISION_RECORD";

    private final semo.back.service.database.pub.repository.ClubMemberPositionRepository
            positionAssignees;
    private final semo.back.service.database.pub.repository.ClubMemberPositionRepository
            memberPositions;
    private final semo.back.service.feature.album.biz.AlbumAccessPolicy albumPolicy;
    private final TodoItemRepository todoItemRepository;
    private final TodoItemAssigneeRepository todoItemAssigneeRepository;
    private final FinanceRequestRepository financeRequestRepository;
    private final FinanceExpenseRepository financeExpenseRepository;
    private final ClubFeedbackRepository clubFeedbackRepository;
    private final ClubHandoverNoteRepository clubHandoverNoteRepository;
    private final DecisionRecordRepository decisionRecordRepository;
    private final ClubTodoPermissionService clubTodoPermissionService;
    private final ClubFinancePermissionService clubFinancePermissionService;
    private final ClubPositionPermissionEvaluator clubPositionPermissionEvaluator;
    private final ClubFeatureService clubFeatureService;
    private final ClubDecisionService clubDecisionService;

    public String requireCanAttach(
            ClubAccessResolver.ClubAccess access, String resourceType, Long resourceId) {
        return switch (resourceType) {
            case "MARKET_ITEM" -> marketPolicy.attach(access, resourceId);
            case "ALBUM_PHOTO" -> albumPolicy.attach(access, resourceId, false);
            case RESOURCE_TODO_ITEM -> {
                TodoItem todo = requireTodo(access.club().getClubId(), resourceId);
                boolean ownsTodo =
                        access.clubProfile()
                                        .getClubProfileId()
                                        .equals(todo.getCreatedByClubProfileId())
                                || isTodoAssignee(todo, access.clubProfile().getClubProfileId());

                if (!ownsTodo
                        && !clubTodoPermissionService.canCreateTodo(access)
                        && !clubTodoPermissionService.canAssignTodo(access)) {
                    throw new SemoException.ForbiddenException("업무 첨부파일을 등록할 권한이 없습니다.");
                }

                yield "CLUB";
            }
            case RESOURCE_FINANCE_REQUEST -> {
                FinanceRequest financeRequest =
                        requireFinanceRequest(access.club().getClubId(), resourceId);
                boolean requester =
                        access.clubProfile()
                                .getClubProfileId()
                                .equals(financeRequest.getRequesterClubProfileId());

                if (!requester && !clubFinancePermissionService.canReviewRequests(access)) {
                    throw new SemoException.ForbiddenException("재정 요청 첨부파일을 등록할 권한이 없습니다.");
                }

                yield "OWNER_AND_OPERATORS";
            }
            case RESOURCE_FINANCE_EXPENSE -> {
                requireFinanceExpense(access.club().getClubId(), resourceId);
                if (!clubFinancePermissionService.canCreateExpenses(access)) {
                    throw new SemoException.ForbiddenException("지출 증빙을 등록할 권한이 없습니다.");
                }

                yield "FINANCE_OPERATORS";
            }
            case RESOURCE_FEEDBACK -> {
                ClubFeedback feedback = requireFeedback(access.club().getClubId(), resourceId);
                boolean submitter =
                        access.clubProfile()
                                .getClubProfileId()
                                .equals(feedback.getSubmitterClubProfileId());

                if (!submitter && !access.isAdmin()) {
                    throw new SemoException.ForbiddenException("피드백 첨부파일을 등록할 권한이 없습니다.");
                }

                yield "OWNER_AND_ADMIN";
            }
            case RESOURCE_HANDOVER_NOTE -> {
                requireEditableHandoverAttachments(access.club().getClubId(), resourceId);
                if (!canManageHandover(access)) {
                    throw new SemoException.ForbiddenException("인수인계 첨부파일을 등록할 권한이 없습니다.");
                }

                yield "HANDOVER_OPERATORS";
            }
            case RESOURCE_DECISION_RECORD -> {
                DecisionRecord decision =
                        requireDecisionRecord(access.club().getClubId(), resourceId);

                clubFeatureService.requireFeatureEnabled(
                        access.club().getClubId(),
                        ClubDecisionService.FEATURE_DECISION_LOG,
                        "회의록·결정");

                if (!"DRAFT".equals(decision.getStatusCode())
                        || !clubDecisionService.canManage(access)) {
                    throw new SemoException.ForbiddenException("초안 상태의 회의록·결정에만 첨부파일을 등록할 수 있습니다.");
                }

                yield "MEMBERS".equals(decision.getVisibilityScope())
                        ? "CLUB"
                        : "DECISION_OPERATORS";
            }
            default -> throw new SemoException.ValidationException("지원하지 않는 첨부 대상입니다.");
        };
    }

    public void requireCanView(
            ClubAccessResolver.ClubAccess access, String resourceType, Long resourceId) {
        switch (resourceType) {
            case "MARKET_ITEM" -> marketPolicy.viewAttachment(access, resourceId);
            case "ALBUM_PHOTO" -> albumPolicy.viewAttachment(access, resourceId);
            case RESOURCE_TODO_ITEM -> {
                TodoItem todo = requireTodo(access.club().getClubId(), resourceId);
                boolean visible =
                        access.clubProfile()
                                        .getClubProfileId()
                                        .equals(todo.getCreatedByClubProfileId())
                                || isTodoAssignee(todo, access.clubProfile().getClubProfileId())
                                || "OPEN_SUPPORT".equals(todo.getAssignmentMode())
                                || clubTodoPermissionService.canViewAdminTodos(access);

                if (!visible) {
                    throw new SemoException.ForbiddenException("업무 첨부파일을 조회할 권한이 없습니다.");
                }
            }
            case RESOURCE_FINANCE_REQUEST -> {
                FinanceRequest financeRequest =
                        requireFinanceRequest(access.club().getClubId(), resourceId);
                boolean requester =
                        access.clubProfile()
                                .getClubProfileId()
                                .equals(financeRequest.getRequesterClubProfileId());

                if (!requester && !clubFinancePermissionService.canViewAdminFinance(access)) {
                    throw new SemoException.ForbiddenException("재정 요청 첨부파일을 조회할 권한이 없습니다.");
                }
            }
            case RESOURCE_FINANCE_EXPENSE -> {
                requireFinanceExpense(access.club().getClubId(), resourceId);
                if (!clubFinancePermissionService.canViewAdminFinance(access)) {
                    throw new SemoException.ForbiddenException("지출 증빙을 조회할 권한이 없습니다.");
                }
            }
            case RESOURCE_FEEDBACK -> {
                ClubFeedback feedback = requireFeedback(access.club().getClubId(), resourceId);
                boolean submitter =
                        access.clubProfile()
                                .getClubProfileId()
                                .equals(feedback.getSubmitterClubProfileId());

                if (!submitter && !access.isAdmin()) {
                    throw new SemoException.ForbiddenException("피드백 첨부파일을 조회할 권한이 없습니다.");
                }
            }
            case RESOURCE_HANDOVER_NOTE -> {
                ClubHandoverNote note = requireHandoverNote(access.club().getClubId(), resourceId);

                clubFeatureService.requireFeatureEnabled(
                        access.club().getClubId(), "HANDOVER", "직책 기록");

                boolean recipient =
                        java.util.Objects.equals(
                                note.getAssignedClubProfileId(),
                                access.clubProfile().getClubProfileId());
                boolean holder =
                        memberPositions
                                .findByClubMemberId(access.membership().getClubMemberId())
                                .stream()
                                .anyMatch(
                                        position ->
                                                java.util.Objects.equals(
                                                        position.getClubPositionId(),
                                                        note.getClubPositionId()));

                if (!canManageHandover(access)
                        && ("DRAFT".equals(note.getStatusCode()) || (!recipient && !holder))) {
                    throw new SemoException.ForbiddenException("인수인계 첨부파일을 조회할 권한이 없습니다.");
                }
            }
            case RESOURCE_DECISION_RECORD -> {
                DecisionRecord decision =
                        requireDecisionRecord(access.club().getClubId(), resourceId);

                clubFeatureService.requireFeatureEnabled(
                        access.club().getClubId(),
                        ClubDecisionService.FEATURE_DECISION_LOG,
                        "회의록·결정");

                if (!clubDecisionService.canViewRecord(access, decision)) {
                    throw new SemoException.ForbiddenException("회의록·결정 첨부파일을 조회할 권한이 없습니다.");
                }
            }
            default -> throw new SemoException.ValidationException("지원하지 않는 첨부 대상입니다.");
        }
    }

    public void requireCanDelete(
            ClubAccessResolver.ClubAccess access, ResourceAttachment attachment) {
        if ("MARKET_ITEM".equals(attachment.getResourceType())) {
            marketPolicy.attach(access, attachment.getResourceId());

            return;
        }

        if ("ALBUM_PHOTO".equals(attachment.getResourceType())) {
            throw new SemoException.ForbiddenException("사진 삭제는 앨범에서 처리해주세요.");
        }

        if (RESOURCE_HANDOVER_NOTE.equals(attachment.getResourceType())) {
            requireEditableHandoverAttachments(
                    access.club().getClubId(), attachment.getResourceId());
        }

        if (!RESOURCE_DECISION_RECORD.equals(attachment.getResourceType())
                && access.clubProfile()
                        .getClubProfileId()
                        .equals(attachment.getUploaderClubProfileId())) {
            return;
        }

        switch (attachment.getResourceType()) {
            case RESOURCE_TODO_ITEM -> {
                requireTodo(access.club().getClubId(), attachment.getResourceId());
                if (!clubTodoPermissionService.canDeleteTodo(access)
                        && !clubTodoPermissionService.canAssignTodo(access)) {
                    throw new SemoException.ForbiddenException("업무 첨부파일을 삭제할 권한이 없습니다.");
                }
            }
            case RESOURCE_FINANCE_REQUEST -> {
                requireFinanceRequest(access.club().getClubId(), attachment.getResourceId());
                if (!clubFinancePermissionService.canReviewRequests(access)) {
                    throw new SemoException.ForbiddenException("재정 요청 첨부파일을 삭제할 권한이 없습니다.");
                }
            }
            case RESOURCE_FINANCE_EXPENSE -> {
                requireFinanceExpense(access.club().getClubId(), attachment.getResourceId());
                if (!clubFinancePermissionService.canCreateExpenses(access)) {
                    throw new SemoException.ForbiddenException("지출 증빙을 삭제할 권한이 없습니다.");
                }
            }
            case RESOURCE_FEEDBACK -> {
                requireFeedback(access.club().getClubId(), attachment.getResourceId());
                if (!access.isAdmin()) {
                    throw new SemoException.ForbiddenException("피드백 첨부파일을 삭제할 권한이 없습니다.");
                }
            }
            case RESOURCE_HANDOVER_NOTE -> {
                requireEditableHandoverAttachments(
                        access.club().getClubId(), attachment.getResourceId());
                if (!canManageHandover(access)) {
                    throw new SemoException.ForbiddenException("인수인계 첨부파일을 삭제할 권한이 없습니다.");
                }
            }
            case RESOURCE_DECISION_RECORD -> {
                DecisionRecord decision =
                        requireDecisionRecord(
                                access.club().getClubId(), attachment.getResourceId());

                clubFeatureService.requireFeatureEnabled(
                        access.club().getClubId(),
                        ClubDecisionService.FEATURE_DECISION_LOG,
                        "회의록·결정");

                if (!"DRAFT".equals(decision.getStatusCode())
                        || !clubDecisionService.canManage(access)) {
                    throw new SemoException.ForbiddenException("초안 상태의 회의록·결정 첨부파일만 삭제할 수 있습니다.");
                }
            }
            default -> throw new SemoException.ValidationException("지원하지 않는 첨부 대상입니다.");
        }
    }

    private TodoItem requireTodo(Long clubId, Long resourceId) {
        return todoItemRepository
                .findByTodoItemIdAndClubId(resourceId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "TodoItem", "todoItemId", resourceId));
    }

    private boolean isTodoAssignee(TodoItem todo, Long clubProfileId) {
        if (todo.getResponsiblePositionId() != null
                && positionAssignees.holdsPosition(
                        todo.getClubId(), todo.getResponsiblePositionId(), clubProfileId)) {
            return true;
        }

        return clubProfileId.equals(todo.getAssignedClubProfileId())
                || todoItemAssigneeRepository.existsByTodoItemIdAndClubProfileId(
                        todo.getTodoItemId(), clubProfileId);
    }

    private FinanceRequest requireFinanceRequest(Long clubId, Long resourceId) {
        return financeRequestRepository
                .findByFinanceRequestIdAndClubId(resourceId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "FinanceRequest", "financeRequestId", resourceId));
    }

    private FinanceExpense requireFinanceExpense(Long clubId, Long resourceId) {
        return financeExpenseRepository
                .findByFinanceExpenseIdAndClubId(resourceId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "FinanceExpense", "financeExpenseId", resourceId));
    }

    private ClubFeedback requireFeedback(Long clubId, Long resourceId) {
        return clubFeedbackRepository
                .findByFeedbackIdAndClubIdAndDeletedFalse(resourceId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "ClubFeedback", "feedbackId", resourceId));
    }

    public String requireCanAttachForUpdate(
            ClubAccessResolver.ClubAccess access, String resourceType, Long resourceId) {
        lockResource(access.club().getClubId(), resourceType, resourceId);

        return requireCanAttach(access, resourceType, resourceId);
    }

    private void lockResource(Long clubId, String resourceType, Long resourceId) {
        switch (resourceType) {
            case "MARKET_ITEM" ->
                    marketItems
                            .lock(resourceId, clubId)
                            .orElseThrow(
                                    () ->
                                            new SemoException.ResourceNotFoundException(
                                                    "장터 물품", "id", resourceId));
            case "ALBUM_PHOTO" -> albumPolicy.lock(clubId, resourceId);
            case RESOURCE_TODO_ITEM ->
                    todoItemRepository
                            .findForUpdate(resourceId, clubId)
                            .orElseThrow(
                                    () ->
                                            new SemoException.ResourceNotFoundException(
                                                    "TodoItem", "todoItemId", resourceId));
            case RESOURCE_FINANCE_REQUEST ->
                    financeRequestRepository
                            .findForUpdate(resourceId, clubId)
                            .orElseThrow(
                                    () ->
                                            new SemoException.ResourceNotFoundException(
                                                    "FinanceRequest",
                                                    "financeRequestId",
                                                    resourceId));
            case RESOURCE_FINANCE_EXPENSE ->
                    financeExpenseRepository
                            .findForUpdate(resourceId, clubId)
                            .orElseThrow(
                                    () ->
                                            new SemoException.ResourceNotFoundException(
                                                    "FinanceExpense",
                                                    "financeExpenseId",
                                                    resourceId));
            case RESOURCE_FEEDBACK ->
                    clubFeedbackRepository
                            .findForUpdate(resourceId, clubId)
                            .orElseThrow(
                                    () ->
                                            new SemoException.ResourceNotFoundException(
                                                    "ClubFeedback", "feedbackId", resourceId));
            case RESOURCE_HANDOVER_NOTE ->
                    clubHandoverNoteRepository
                            .findForUpdate(resourceId, clubId)
                            .orElseThrow(
                                    () ->
                                            new SemoException.ResourceNotFoundException(
                                                    "ClubHandoverNote",
                                                    "clubHandoverNoteId",
                                                    resourceId));
            case RESOURCE_DECISION_RECORD ->
                    decisionRecordRepository
                            .findForUpdate(resourceId, clubId)
                            .orElseThrow(
                                    () ->
                                            new SemoException.ResourceNotFoundException(
                                                    "DecisionRecord",
                                                    "decisionRecordId",
                                                    resourceId));
            default -> throw new SemoException.ValidationException("지원하지 않는 첨부 대상입니다.");
        }
    }

    private ClubHandoverNote requireHandoverNote(Long clubId, Long resourceId) {
        return clubHandoverNoteRepository
                .findByClubHandoverNoteIdAndClubIdAndDeletedFalse(resourceId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "ClubHandoverNote", "clubHandoverNoteId", resourceId));
    }

    private DecisionRecord requireDecisionRecord(Long clubId, Long resourceId) {
        return decisionRecordRepository
                .findByDecisionRecordIdAndClubIdAndDeletedFalse(resourceId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "DecisionRecord", "decisionRecordId", resourceId));
    }

    private void requireEditableHandoverAttachments(Long clubId, Long noteId) {
        clubFeatureService.requireFeatureEnabled(clubId, "HANDOVER", "직책 기록");

        if (!"DRAFT".equals(requireHandoverNote(clubId, noteId).getStatusCode())) {
            throw new SemoException.ConflictException("전달된 첨부는 변경할 수 없습니다. 보완 자료는 발행 문서로 연결해주세요.");
        }
    }

    private boolean canManageHandover(ClubAccessResolver.ClubAccess access) {
        return access.isAdmin()
                || clubPositionPermissionEvaluator.hasPermission(
                        access, ClubPositionPermissionEvaluator.PERMISSION_HANDOVER_MANAGE);
    }
}
