package semo.back.service.feature.club.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.profile.biz.PersonalShowcaseService;
import semo.back.service.feature.profile.vo.ShowcaseContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}")
public class ClubApplicantShowcaseController {
    private final PersonalShowcaseService showcase;

    @ModelAttribute
    public void preventCaching(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/admin/more/join-requests/{requestId}/showcase")
    public ResponseDataDTO<ApplicantShowcase> getApplicant(
            @PathVariable Long clubId, @PathVariable Long requestId, UserContext context) {
        return ResponseDataDTO.of(
                showcase.getApplicant(clubId, requestId, userKey(context)), "신청자 활동 소개 조회 성공");
    }

    @GetMapping("/join-requests/me/showcase")
    public ResponseDataDTO<MyApplicationShowcase> getOwn(
            @PathVariable Long clubId, UserContext context) {
        return ResponseDataDTO.of(
                showcase.getMyApplication(clubId, userKey(context)), "내 신청 공개 정보 조회 성공");
    }

    @PutMapping("/join-requests/me/showcase")
    public ResponseDataDTO<MyApplicationShowcase> updateOwn(
            @PathVariable Long clubId,
            UserContext context,
            @Valid @RequestBody ShareSelection body) {
        return ResponseDataDTO.of(
                showcase.updateMyApplication(clubId, userKey(context), body), "신청 공개 정보 저장 성공");
    }

    private String userKey(UserContext context) {
        if (context == null || !StringUtils.hasText(context.getUserKey())) {
            throw new SemoException.UnauthorizedException("Login required");
        }

        return context.getUserKey();
    }
}
