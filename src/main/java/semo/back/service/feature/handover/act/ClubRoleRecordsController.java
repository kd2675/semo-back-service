package semo.back.service.feature.handover.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.handover.biz.ClubHandoverService;
import semo.back.service.feature.handover.vo.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}/more/handover")
@RequiredArgsConstructor
public class ClubRoleRecordsController {
    private final ClubHandoverService service;

    @GetMapping
    public ResponseDataDTO<RoleRecordsResponse> records(
            @PathVariable Long clubId,
            @RequestParam(required = false) Long positionId,
            @RequestParam(required = false) Long termId,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page,
            UserContext context) {
        return ResponseDataDTO.of(
                service.getRoleRecords(clubId, key(context), positionId, termId, q, page),
                "직책 기록 조회 성공");
    }

    @GetMapping("/notes/{noteId}/history")
    public ResponseDataDTO<java.util.List<HandoverHistoryResponse>> history(
            @PathVariable Long clubId, @PathVariable Long noteId, UserContext context) {
        return ResponseDataDTO.of(
                service.getHistory(clubId, noteId, key(context)), "인수인계 이력 조회 성공");
    }

    @PutMapping("/notes/{noteId}/acknowledge")
    public ResponseDataDTO<ClubHandoverNoteResponse> acknowledge(
            @PathVariable Long clubId,
            @PathVariable Long noteId,
            @Valid @RequestBody HandoverReviewRequest request,
            UserContext context) {
        return ResponseDataDTO.of(
                service.acknowledgeHandoverNote(clubId, noteId, key(context), request), "인수 확인 성공");
    }

    @PutMapping("/notes/{noteId}/request-changes")
    public ResponseDataDTO<ClubHandoverNoteResponse> changes(
            @PathVariable Long clubId,
            @PathVariable Long noteId,
            @Valid @RequestBody HandoverReviewRequest request,
            UserContext context) {
        return ResponseDataDTO.of(
                service.requestChanges(clubId, noteId, key(context), request), "보완 요청 성공");
    }

    @GetMapping("/notes/{noteId}/references")
    public ResponseDataDTO<
                    java.util.List<
                            semo.back.service.feature.handover.biz.HandoverReferenceService.View>>
            references(
                    @PathVariable Long clubId,
                    @PathVariable Long noteId,
                    @RequestParam(required = false) Long historyId,
                    UserContext context) {
        return ResponseDataDTO.of(
                service.references(clubId, noteId, key(context), historyId), "관련 자료 조회 성공");
    }

    @GetMapping("/reference-options")
    public ResponseDataDTO<
                    java.util.List<
                            semo.back.service.feature.handover.biz.HandoverReferenceService.View>>
            options(@PathVariable Long clubId, UserContext context) {
        return ResponseDataDTO.of(
                service.referenceOptions(clubId, key(context)), "관련 자료 선택 항목 조회 성공");
    }

    private String key(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("Login required");
        }

        return context.getUserKey();
    }
}
