package semo.back.service.feature.club.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.club.biz.ClubMembershipService;

import web.common.core.response.base.dto.ResponseDataDTO;

@RestController
@RequirePrincipalRole
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}/membership")
public class ClubMembershipController {
    private final ClubMembershipService memberships;

    @GetMapping("/withdrawal")
    public ResponseDataDTO<ClubMembershipService.Departure> getDeparture(
            @PathVariable Long clubId, UserContext context) {
        return ResponseDataDTO.of(
                memberships.getDeparture(clubId, userKey(context)), "모임 탈퇴 안내 조회 성공");
    }

    @PostMapping("/withdrawal")
    public ResponseDataDTO<Boolean> withdraw(
            @PathVariable Long clubId,
            UserContext context,
            @RequestBody ClubMembershipService.Withdraw body) {
        memberships.withdraw(clubId, userKey(context), body);

        return ResponseDataDTO.of(true, "모임 탈퇴 완료");
    }

    private String userKey(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return context.getUserKey();
    }
}
