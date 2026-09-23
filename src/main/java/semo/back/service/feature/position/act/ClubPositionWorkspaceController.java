package semo.back.service.feature.position.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.position.biz.ClubPositionWorkspaceService;

import web.common.core.response.base.dto.ResponseDataDTO;

@RestController
@RequirePrincipalRole
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}")
public class ClubPositionWorkspaceController {
    private final ClubPositionWorkspaceService service;

    @GetMapping("/more/roles")
    public ResponseDataDTO<ClubPositionWorkspaceService.Workspace> workspace(
            @PathVariable Long clubId,
            UserContext context,
            @RequestParam(required = false) Long positionId,
            @RequestParam(required = false) Long beforeId,
            @RequestParam(required = false) Long actorId,
            @RequestParam(defaultValue = "") String q) {
        return ResponseDataDTO.of(
                service.get(clubId, key(context), positionId, beforeId, actorId, q),
                "직책 업무와 활동 조회 성공");
    }

    @GetMapping("/admin/more/roles/activity")
    public ResponseDataDTO<ClubPositionWorkspaceService.Workspace> adminWorkspace(
            @PathVariable Long clubId,
            UserContext context,
            @RequestParam(required = false) Long positionId,
            @RequestParam(required = false) Long beforeId,
            @RequestParam(required = false) Long actorId,
            @RequestParam(defaultValue = "") String q) {
        return ResponseDataDTO.of(
                service.getAdmin(clubId, key(context), positionId, beforeId, actorId, q),
                "직책 운영 활동 조회 성공");
    }

    @GetMapping("/more/roles/{positionId}/history")
    public ResponseDataDTO<ClubPositionWorkspaceService.WorkPage> history(
            @PathVariable Long clubId,
            @PathVariable Long positionId,
            @RequestParam(required = false) Long beforeId,
            UserContext context) {
        return ResponseDataDTO.of(
                service.history(clubId, key(context), positionId, beforeId, false),
                "이전 직책 업무 조회 성공");
    }

    @GetMapping("/admin/more/roles/{positionId}/history")
    public ResponseDataDTO<ClubPositionWorkspaceService.WorkPage> adminHistory(
            @PathVariable Long clubId,
            @PathVariable Long positionId,
            @RequestParam(required = false) Long beforeId,
            UserContext context) {
        return ResponseDataDTO.of(
                service.history(clubId, key(context), positionId, beforeId, true),
                "이전 직책 업무 운영 조회 성공");
    }

    @GetMapping("/more/roles/{positionId}/todos/{todoId}")
    public ResponseDataDTO<ClubPositionWorkspaceService.WorkDetail> work(
            @PathVariable Long clubId,
            @PathVariable Long positionId,
            @PathVariable Long todoId,
            UserContext context) {
        return ResponseDataDTO.of(
                service.workDetail(clubId, key(context), positionId, todoId, false),
                "직책 업무 원본 조회 성공");
    }

    @GetMapping("/admin/more/roles/{positionId}/todos/{todoId}")
    public ResponseDataDTO<ClubPositionWorkspaceService.WorkDetail> adminWork(
            @PathVariable Long clubId,
            @PathVariable Long positionId,
            @PathVariable Long todoId,
            UserContext context) {
        return ResponseDataDTO.of(
                service.workDetail(clubId, key(context), positionId, todoId, true),
                "직책 업무 운영 원본 조회 성공");
    }

    @PostMapping("/admin/more/roles/{positionId}/todos")
    public ResponseDataDTO<Long> createWork(
            @PathVariable Long clubId,
            @PathVariable Long positionId,
            UserContext context,
            @Valid @RequestBody ClubPositionWorkspaceService.WorkRequest request) {
        return ResponseDataDTO.of(
                service.createWork(clubId, key(context), positionId, request), "직책 업무 등록 성공");
    }

    private String key(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return context.getUserKey();
    }
}
