package semo.back.service.feature.rule.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.rule.biz.ClubRuleService;
import semo.back.service.feature.rule.vo.RuleDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubRuleController {
    private final ClubRuleService service;

    @GetMapping("/more/rules")
    public ResponseDataDTO<RuleDtos.Page> userList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), false, status, query, page), "요청을 처리했습니다.");
    }

    @GetMapping("/more/rules/{ruleId}")
    public ResponseDataDTO<RuleDtos.Detail> userDetail(
            @PathVariable Long clubId,
            @PathVariable Long ruleId,
            UserContext user,
            @RequestParam(required = false) Integer version,
            @RequestParam(defaultValue = "0") int historyPage) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), ruleId, false, version, historyPage),
                "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/rules")
    public ResponseDataDTO<RuleDtos.Page> adminList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), true, status, query, page), "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/rules/{ruleId}")
    public ResponseDataDTO<RuleDtos.Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long ruleId,
            UserContext user,
            @RequestParam(required = false) Integer version,
            @RequestParam(defaultValue = "0") int historyPage) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), ruleId, true, version, historyPage),
                "요청을 처리했습니다.");
    }

    @GetMapping("/more/rules/publications/{publicationId}")
    public ResponseDataDTO<RuleDtos.Detail> publication(
            @PathVariable Long clubId, @PathVariable Long publicationId, UserContext user) {
        return ResponseDataDTO.of(
                service.publication(clubId, key(user), publicationId), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/rules")
    public ResponseDataDTO<RuleDtos.Detail> create(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody RuleDtos.DraftRequest input) {
        return ResponseDataDTO.of(service.create(clubId, key(user), input), "회칙 초안을 저장했습니다.");
    }

    @PutMapping("/admin/more/rules/{ruleId}")
    public ResponseDataDTO<RuleDtos.Detail> edit(
            @PathVariable Long clubId,
            @PathVariable Long ruleId,
            UserContext user,
            @Valid @RequestBody RuleDtos.DraftRequest input) {
        return ResponseDataDTO.of(service.edit(clubId, key(user), ruleId, input), "개정 초안을 저장했습니다.");
    }

    @PostMapping("/more/rules/{ruleId}/acknowledgements")
    public ResponseDataDTO<RuleDtos.Detail> acknowledge(
            @PathVariable Long clubId,
            @PathVariable Long ruleId,
            UserContext user,
            @Valid @RequestBody RuleDtos.AcknowledgeRequest input) {
        return ResponseDataDTO.of(
                service.acknowledge(clubId, key(user), ruleId, input.versionNumber()),
                "회칙 확인을 기록했습니다.");
    }

    @GetMapping("/admin/more/rules/{ruleId}/versions/{number}/acknowledgements")
    public ResponseDataDTO<RuleDtos.Acknowledgements> acknowledgements(
            @PathVariable Long clubId,
            @PathVariable Long ruleId,
            @PathVariable int number,
            UserContext user,
            @RequestParam(defaultValue = "false") boolean historical,
            @RequestParam(defaultValue = "false") boolean pendingOnly,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.acknowledgements(
                        clubId, key(user), ruleId, number, historical, pendingOnly, page),
                "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/rules/{ruleId}/versions/{number}/cancel")
    public ResponseDataDTO<RuleDtos.Detail> cancel(
            @PathVariable Long clubId,
            @PathVariable Long ruleId,
            @PathVariable int number,
            UserContext user,
            @Valid @RequestBody RuleDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.cancel(clubId, key(user), ruleId, number, input), "시행 예고를 취소했습니다.");
    }

    @PostMapping("/admin/more/rules/{ruleId}/publish")
    public ResponseDataDTO<RuleDtos.Detail> publish(
            @PathVariable Long clubId,
            @PathVariable Long ruleId,
            UserContext user,
            @Valid @RequestBody RuleDtos.ActionRequest input) {
        return ResponseDataDTO.of(service.publish(clubId, key(user), ruleId, input), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/rules/{ruleId}/archive")
    public ResponseDataDTO<RuleDtos.Detail> archive(
            @PathVariable Long clubId,
            @PathVariable Long ruleId,
            UserContext user,
            @Valid @RequestBody RuleDtos.ActionRequest input) {
        return ResponseDataDTO.of(service.archive(clubId, key(user), ruleId, input), "요청을 처리했습니다.");
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
