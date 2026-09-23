package semo.back.service.feature.manitto.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.manitto.biz.ManittoService;
import semo.back.service.feature.manitto.vo.ManittoDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ManittoController {
    private final ManittoService service;

    @ModelAttribute
    public void privateResponse(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/more/manitto")
    public ResponseDataDTO<ManittoDtos.Page> userList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), false, status, query, page), "마니또를 조회했습니다.");
    }

    @GetMapping("/more/manitto/{manittoId}")
    public ResponseDataDTO<ManittoDtos.Detail> userDetail(
            @PathVariable Long clubId,
            @PathVariable Long manittoId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), manittoId, false, page), "마니또를 조회했습니다.");
    }

    @PostMapping("/more/manitto/{manittoId}/{action}")
    public ResponseDataDTO<ManittoDtos.Detail> userAction(
            @PathVariable Long clubId,
            @PathVariable Long manittoId,
            @PathVariable String action,
            UserContext user,
            @Valid @RequestBody ManittoDtos.ActionInput input) {
        return ResponseDataDTO.of(
                service.participate(clubId, key(user), manittoId, action, input),
                "마니또 상태를 저장했습니다.");
    }

    @GetMapping("/admin/more/manitto")
    public ResponseDataDTO<ManittoDtos.Page> adminList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), true, status, query, page), "마니또를 조회했습니다.");
    }

    @GetMapping("/admin/more/manitto/{manittoId}")
    public ResponseDataDTO<ManittoDtos.Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long manittoId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), manittoId, true, page), "마니또를 조회했습니다.");
    }

    @PostMapping("/admin/more/manitto/{manittoId}/{action}")
    public ResponseDataDTO<ManittoDtos.Detail> adminAction(
            @PathVariable Long clubId,
            @PathVariable Long manittoId,
            @PathVariable String action,
            UserContext user,
            @Valid @RequestBody ManittoDtos.ActionInput input) {
        return ResponseDataDTO.of(
                service.operate(clubId, key(user), manittoId, action, input), "마니또 상태를 저장했습니다.");
    }

    @PostMapping("/admin/more/manitto")
    public ResponseDataDTO<ManittoDtos.Detail> create(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody ManittoDtos.CreateInput input) {
        return ResponseDataDTO.of(service.create(clubId, key(user), input), "마니또 모집을 등록했습니다.");
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
