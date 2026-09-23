package semo.back.service.feature.help.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.help.biz.HelpService;
import semo.back.service.feature.help.vo.HelpDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class HelpController {
    private final HelpService service;

    @ModelAttribute
    public void privateResponse(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/more/help-requests")
    public ResponseDataDTO<HelpDtos.Page> userList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "ALL") String scope,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), false, status, scope, query, page),
                "도움 요청을 조회했습니다.");
    }

    @GetMapping("/more/help-requests/{id}")
    public ResponseDataDTO<HelpDtos.Detail> userDetail(
            @PathVariable Long clubId,
            @PathVariable Long id,
            UserContext user,
            @RequestParam(defaultValue = "0") int offerPage,
            @RequestParam(defaultValue = "0") int historyPage) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), id, false, offerPage, historyPage),
                "도움 요청을 조회했습니다.");
    }

    @GetMapping("/admin/more/help-requests")
    public ResponseDataDTO<HelpDtos.Page> adminList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "ALL") String scope,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), true, status, scope, query, page),
                "도움 요청을 조회했습니다.");
    }

    @GetMapping("/admin/more/help-requests/{id}")
    public ResponseDataDTO<HelpDtos.Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long id,
            UserContext user,
            @RequestParam(defaultValue = "0") int offerPage,
            @RequestParam(defaultValue = "0") int historyPage) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), id, true, offerPage, historyPage),
                "도움 요청을 조회했습니다.");
    }

    @PostMapping("/more/help-requests")
    public ResponseDataDTO<HelpDtos.Detail> create(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody HelpDtos.RequestInput input) {
        return ResponseDataDTO.of(service.save(clubId, key(user), null, input), "도움 요청을 등록했습니다.");
    }

    @PutMapping("/more/help-requests/{id}")
    public ResponseDataDTO<HelpDtos.Detail> edit(
            @PathVariable Long clubId,
            @PathVariable Long id,
            UserContext user,
            @Valid @RequestBody HelpDtos.RequestInput input) {
        return ResponseDataDTO.of(service.save(clubId, key(user), id, input), "도움 요청을 수정했습니다.");
    }

    @PostMapping("/more/help-requests/{id}/actions/{action}")
    public ResponseDataDTO<HelpDtos.Detail> action(
            @PathVariable Long clubId,
            @PathVariable Long id,
            @PathVariable String action,
            UserContext user,
            @Valid @RequestBody HelpDtos.ActionInput input) {
        return ResponseDataDTO.of(
                service.action(clubId, key(user), id, action, input), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/help-requests/{id}/cancel")
    public ResponseDataDTO<HelpDtos.Detail> cancel(
            @PathVariable Long clubId,
            @PathVariable Long id,
            UserContext user,
            @Valid @RequestBody HelpDtos.ActionInput input) {
        return ResponseDataDTO.of(
                service.cancelByAdmin(clubId, key(user), id, input), "도움 요청을 운영 취소했습니다.");
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
