package semo.back.service.feature.contentops.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.util.StringUtils;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.contentops.biz.ClubContentOperationsService;
import semo.back.service.feature.contentops.vo.ClubContentOperationsResponse;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}/admin/content")
@RequiredArgsConstructor
public class ClubContentOperationsController {
    private final ClubContentOperationsService service;

    @GetMapping("/{space}")
    public ResponseDataDTO<ClubContentOperationsResponse> getContent(
            @PathVariable Long clubId,
            @PathVariable String space,
            @RequestParam(defaultValue = "ALL") String kind,
            @RequestParam(defaultValue = "ALL") String filter,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            UserContext user) {
        if (user == null || !StringUtils.hasText(user.getUserKey())) {
            throw new SemoException.UnauthorizedException("Login required");
        }
        if (!space.equals("board") && !space.equals("schedule")) {
            throw new SemoException.ValidationException("지원하지 않는 운영 화면입니다.");
        }

        return ResponseDataDTO.of(
                service.getContent(
                        clubId,
                        user.getUserKey(),
                        space.equals("board"),
                        kind,
                        filter,
                        search,
                        page),
                "운영 콘텐츠 조회 성공");
    }
}
