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
@RequestMapping("/api/semo/v1/clubs/{clubId}/more/roles")
public class ClubPositionWorkspaceController {
    private final ClubPositionWorkspaceService service;
    @GetMapping
    public ResponseDataDTO<ClubPositionWorkspaceService.Workspace> workspace(@PathVariable Long clubId, UserContext context,
            @RequestParam(required = false) Long positionId, @RequestParam(required = false) Long beforeId,
            @RequestParam(required = false) Long actorId, @RequestParam(defaultValue = "") String q) {
        return ResponseDataDTO.of(service.get(clubId, key(context), positionId, beforeId, actorId, q), "직책 업무와 활동 조회 성공");
    }
    @PostMapping("/{positionId}/todos")
    public ResponseDataDTO<Long> createWork(@PathVariable Long clubId, @PathVariable Long positionId, UserContext context,
            @Valid @RequestBody ClubPositionWorkspaceService.WorkRequest request) {
        return ResponseDataDTO.of(service.createWork(clubId, key(context), positionId, request), "직책 업무 등록 성공");
    }
    private String key(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        return context.getUserKey();
    }
}
