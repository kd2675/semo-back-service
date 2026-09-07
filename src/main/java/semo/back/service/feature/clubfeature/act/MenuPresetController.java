package semo.back.service.feature.clubfeature.act;

import java.util.List;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.clubfeature.biz.MenuPresetService;
import semo.back.service.feature.clubfeature.vo.CreateMenuPresetRequest;
import semo.back.service.feature.clubfeature.vo.MenuPresetResponse;
import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/menu-presets")
public class MenuPresetController {
    private final MenuPresetService menuPresetService;

    /** Lists only the authenticated user's saved menu configurations, across their clubs. */
    @GetMapping
    public ResponseDataDTO<List<MenuPresetResponse>> getPresets(UserContext context) {
        return ResponseDataDTO.of(menuPresetService.getPresets(requireUserKey(context)), "내 메뉴 프리셋 조회 성공");
    }

    /** Creates a named private snapshot; applying it still uses the club's admin-only features API. */
    @PostMapping
    public ResponseDataDTO<MenuPresetResponse> createPreset(@Valid @RequestBody CreateMenuPresetRequest request, UserContext context) {
        return ResponseDataDTO.of(menuPresetService.createPreset(requireUserKey(context), request), "내 메뉴 프리셋 저장 성공");
    }

    /** Removes an owned snapshot, not the club configuration it was created from. */
    @DeleteMapping("/{presetId}")
    public ResponseDataDTO<Long> deletePreset(@PathVariable Long presetId, UserContext context) {
        return ResponseDataDTO.of(menuPresetService.deletePreset(requireUserKey(context), presetId), "내 메뉴 프리셋 삭제 성공");
    }

    private String requireUserKey(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }
        return context.getUserKey();
    }
}
