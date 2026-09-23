package semo.back.service.feature.profile.act;

import java.util.List;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.profile.biz.PersonalProfileBadgeService;
import semo.back.service.feature.profile.vo.ProfileBadgeContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/profile/badges")
@RequiredArgsConstructor
public class ProfileBadgeController {
    private final PersonalProfileBadgeService service;

    @ModelAttribute
    public void noCache(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/featured")
    public ResponseDataDTO<FeaturedBadges> get(UserContext context) {
        return ResponseDataDTO.of(service.get(userKey(context)), "대표 뱃지 조회 성공");
    }

    @PutMapping("/featured")
    public ResponseDataDTO<FeaturedBadges> update(
            UserContext context, @Valid @RequestBody UpdateFeaturedBadges body) {
        return ResponseDataDTO.of(service.update(userKey(context), body), "대표 뱃지 저장 성공");
    }

    @PostMapping("/lookup")
    public ResponseDataDTO<List<LookupResult>> lookup(
            UserContext context, @Valid @RequestBody Lookup body) {
        return ResponseDataDTO.of(service.lookup(userKey(context), body), "프로필 뱃지 조회 성공");
    }

    private String userKey(UserContext context) {
        if (context == null || !StringUtils.hasText(context.getUserKey())) {
            throw new SemoException.UnauthorizedException("Login required");
        }

        return context.getUserKey();
    }
}
