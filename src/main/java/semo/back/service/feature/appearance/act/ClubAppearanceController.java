package semo.back.service.feature.appearance.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.feature.appearance.biz.ClubAppearanceService;
import semo.back.service.feature.appearance.vo.ClubAppearanceResponse;
import semo.back.service.feature.appearance.vo.UpdateClubAppearanceRequest;
import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}")
public class ClubAppearanceController {
    private final ClubAppearanceService appearanceService;

    /** Member-visible appearance only; no administrative configuration is disclosed. */
    @GetMapping("/appearance")
    public ResponseDataDTO<ClubAppearanceResponse> get(@PathVariable Long clubId, UserContext context) {
        return ResponseDataDTO.of(appearanceService.get(clubId, context.getUserKey()), "모임 테마 조회 성공");
    }

    /** OWNER/ADMIN-only shared appearance update with an explicit preview revision. */
    @PutMapping("/admin/appearance")
    public ResponseDataDTO<ClubAppearanceResponse> update(@PathVariable Long clubId,
            @Valid @RequestBody UpdateClubAppearanceRequest request, UserContext context) {
        return ResponseDataDTO.of(appearanceService.update(clubId, context.getUserKey(), request), "모임 테마 저장 성공");
    }
}
