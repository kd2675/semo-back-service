package semo.back.service.feature.document.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.document.biz.ClubDocumentService;
import semo.back.service.feature.document.vo.DocumentDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubDocumentController {
    private final ClubDocumentService service;

    @GetMapping("/more/documents")
    public ResponseDataDTO<DocumentDtos.Page> userList(
            @PathVariable Long clubId,
            UserContext userContext,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, userKey(userContext), false, page), "요청을 처리했습니다.");
    }

    @GetMapping("/more/documents/{documentId}")
    public ResponseDataDTO<DocumentDtos.Detail> userDetail(
            @PathVariable Long clubId, UserContext userContext, @PathVariable Long documentId) {
        return ResponseDataDTO.of(
                service.detail(clubId, userKey(userContext), documentId, false), "요청을 처리했습니다.");
    }

    @GetMapping("/more/documents/{documentId}/versions")
    public ResponseDataDTO<DocumentDtos.Versions> userVersions(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long documentId,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.versions(clubId, userKey(userContext), documentId, false, page),
                "요청을 처리했습니다.");
    }

    @GetMapping("/more/documents/{documentId}/versions/{versionNumber}")
    public ResponseDataDTO<DocumentDtos.Version> userVersion(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long documentId,
            @PathVariable int versionNumber) {
        return ResponseDataDTO.of(
                service.version(clubId, userKey(userContext), documentId, false, versionNumber),
                "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/documents")
    public ResponseDataDTO<DocumentDtos.Page> adminList(
            @PathVariable Long clubId,
            UserContext userContext,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, userKey(userContext), true, page), "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/documents/{documentId}")
    public ResponseDataDTO<DocumentDtos.Detail> adminDetail(
            @PathVariable Long clubId, UserContext userContext, @PathVariable Long documentId) {
        return ResponseDataDTO.of(
                service.detail(clubId, userKey(userContext), documentId, true), "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/documents/{documentId}/versions")
    public ResponseDataDTO<DocumentDtos.Versions> adminVersions(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long documentId,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.versions(clubId, userKey(userContext), documentId, true, page),
                "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/documents/{documentId}/versions/{versionNumber}")
    public ResponseDataDTO<DocumentDtos.Version> adminVersion(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long documentId,
            @PathVariable int versionNumber) {
        return ResponseDataDTO.of(
                service.version(clubId, userKey(userContext), documentId, true, versionNumber),
                "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/documents")
    public ResponseDataDTO<DocumentDtos.Detail> create(
            @PathVariable Long clubId,
            UserContext userContext,
            @Valid @RequestBody DocumentDtos.DraftRequest request) {
        return ResponseDataDTO.of(
                service.create(clubId, userKey(userContext), request), "요청을 처리했습니다.");
    }

    @PutMapping("/admin/more/documents/{documentId}")
    public ResponseDataDTO<DocumentDtos.Detail> edit(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long documentId,
            @Valid @RequestBody DocumentDtos.DraftRequest request) {
        return ResponseDataDTO.of(
                service.edit(clubId, userKey(userContext), documentId, request), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/documents/{documentId}/publish")
    public ResponseDataDTO<DocumentDtos.Detail> publish(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long documentId,
            @Valid @RequestBody DocumentDtos.ActionRequest request) {
        return ResponseDataDTO.of(
                service.publish(clubId, userKey(userContext), documentId, request), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/documents/{documentId}/archive")
    public ResponseDataDTO<DocumentDtos.Detail> archive(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long documentId,
            @Valid @RequestBody DocumentDtos.ActionRequest request) {
        return ResponseDataDTO.of(
                service.archive(clubId, userKey(userContext), documentId, request), "요청을 처리했습니다.");
    }

    private String userKey(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return context.getUserKey();
    }
}
