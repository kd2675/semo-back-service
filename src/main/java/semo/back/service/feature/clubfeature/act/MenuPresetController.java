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

    /**
     * 현재 인증 계정의 저장된 메뉴 프리셋 목록을 반환한다.
     *
     * 처리 규칙: 프리셋 소유권은 요청 본문의 계정 ID가 아니라 사용자 컨텍스트로 결정한다.
     */
    @GetMapping
    public ResponseDataDTO<List<MenuPresetResponse>> getPresets(UserContext context) {
        return ResponseDataDTO.of(
                menuPresetService.getPresets(requireUserKey(context)), "내 메뉴 프리셋 조회 성공");
    }

    /**
     * 현재 계정의 이름 있는 메뉴 구성 스냅샷을 저장한다.
     *
     * 처리 규칙: 프리셋 저장 경로만 호출하며 모임의 활성 기능 적용은 별도 관리자 API가 담당한다.
     */
    @PostMapping
    public ResponseDataDTO<MenuPresetResponse> createPreset(
            @Valid @RequestBody CreateMenuPresetRequest request, UserContext context) {
        return ResponseDataDTO.of(
                menuPresetService.createPreset(requireUserKey(context), request), "내 메뉴 프리셋 저장 성공");
    }

    /**
     * 현재 계정이 소유한 메뉴 프리셋을 삭제한다.
     *
     * 처리 규칙: 저장된 스냅샷을 제거하며 원래 모임의 기능 구성은 변경하지 않는다.
     */
    @DeleteMapping("/{presetId}")
    public ResponseDataDTO<Long> deletePreset(@PathVariable Long presetId, UserContext context) {
        return ResponseDataDTO.of(
                menuPresetService.deletePreset(requireUserKey(context), presetId),
                "내 메뉴 프리셋 삭제 성공");
    }

    private String requireUserKey(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return context.getUserKey();
    }
}
