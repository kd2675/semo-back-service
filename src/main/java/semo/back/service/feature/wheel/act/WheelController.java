package semo.back.service.feature.wheel.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.wheel.biz.WheelService;
import semo.back.service.feature.wheel.vo.WheelDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class WheelController {
    private final WheelService service;

    @ModelAttribute
    public void privateResponse(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/more/wheels")
    public ResponseDataDTO<WheelDtos.Page> userList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), false, status, query, page), "돌림판을 조회했습니다.");
    }

    @GetMapping("/more/wheels/{wheelId}")
    public ResponseDataDTO<WheelDtos.Detail> userDetail(
            @PathVariable Long clubId,
            @PathVariable Long wheelId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), wheelId, false, page), "돌림판을 조회했습니다.");
    }

    @PostMapping("/more/wheels")
    public ResponseDataDTO<WheelDtos.Detail> userCreate(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody WheelDtos.SaveRequest input) {
        return ResponseDataDTO.of(service.create(clubId, key(user), false, input), "돌림판을 저장했습니다.");
    }

    @PutMapping("/more/wheels/{wheelId}")
    public ResponseDataDTO<WheelDtos.Detail> userEdit(
            @PathVariable Long clubId,
            @PathVariable Long wheelId,
            UserContext user,
            @Valid @RequestBody WheelDtos.SaveRequest input) {
        return ResponseDataDTO.of(
                service.edit(clubId, key(user), wheelId, false, input), "돌림판을 저장했습니다.");
    }

    @PostMapping("/more/wheels/{wheelId}/archive")
    public ResponseDataDTO<WheelDtos.Detail> userArchive(
            @PathVariable Long clubId,
            @PathVariable Long wheelId,
            UserContext user,
            @Valid @RequestBody WheelDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.changeStatus(clubId, key(user), wheelId, false, true, input),
                "돌림판 상태를 변경했습니다.");
    }

    @PostMapping("/more/wheels/{wheelId}/restore")
    public ResponseDataDTO<WheelDtos.Detail> userRestore(
            @PathVariable Long clubId,
            @PathVariable Long wheelId,
            UserContext user,
            @Valid @RequestBody WheelDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.changeStatus(clubId, key(user), wheelId, false, false, input),
                "돌림판 상태를 변경했습니다.");
    }

    @GetMapping("/admin/more/wheels")
    public ResponseDataDTO<WheelDtos.Page> adminList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), true, status, query, page), "돌림판을 조회했습니다.");
    }

    @GetMapping("/admin/more/wheels/{wheelId}")
    public ResponseDataDTO<WheelDtos.Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long wheelId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), wheelId, true, page), "돌림판을 조회했습니다.");
    }

    @PostMapping("/admin/more/wheels")
    public ResponseDataDTO<WheelDtos.Detail> adminCreate(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody WheelDtos.SaveRequest input) {
        return ResponseDataDTO.of(service.create(clubId, key(user), true, input), "돌림판을 저장했습니다.");
    }

    @PutMapping("/admin/more/wheels/{wheelId}")
    public ResponseDataDTO<WheelDtos.Detail> adminEdit(
            @PathVariable Long clubId,
            @PathVariable Long wheelId,
            UserContext user,
            @Valid @RequestBody WheelDtos.SaveRequest input) {
        return ResponseDataDTO.of(
                service.edit(clubId, key(user), wheelId, true, input), "돌림판을 저장했습니다.");
    }

    @PostMapping("/admin/more/wheels/{wheelId}/archive")
    public ResponseDataDTO<WheelDtos.Detail> adminArchive(
            @PathVariable Long clubId,
            @PathVariable Long wheelId,
            UserContext user,
            @Valid @RequestBody WheelDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.changeStatus(clubId, key(user), wheelId, true, true, input),
                "돌림판 상태를 변경했습니다.");
    }

    @PostMapping("/admin/more/wheels/{wheelId}/restore")
    public ResponseDataDTO<WheelDtos.Detail> adminRestore(
            @PathVariable Long clubId,
            @PathVariable Long wheelId,
            UserContext user,
            @Valid @RequestBody WheelDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.changeStatus(clubId, key(user), wheelId, true, false, input),
                "돌림판 상태를 변경했습니다.");
    }

    @PostMapping("/more/wheels/{wheelId}/spin")
    public ResponseDataDTO<WheelDtos.Spin> spin(
            @PathVariable Long clubId,
            @PathVariable Long wheelId,
            UserContext user,
            @Valid @RequestBody WheelDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.spin(clubId, key(user), wheelId, input), "선택 결과를 저장했습니다.");
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
