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

    /**
     * 활성 회원에게 모임의 공유 외관을 반환한다.
     *
     * 처리 규칙: 외관 서비스의 회원 조회 경로에 위임하며 운영 설정 전체를 제공하지 않는다.
     */
    @GetMapping("/appearance")
    public ResponseDataDTO<ClubAppearanceResponse> get(
            @PathVariable Long clubId, UserContext context) {
        return ResponseDataDTO.of(
                appearanceService.get(clubId, context.getUserKey()), "모임 테마 조회 성공");
    }

    /**
     * 모임 관리자의 외관 변경 요청을 서비스에 전달한다.
     *
     * 처리 규칙: 요청의 미리보기 revision을 포함해 OWNER·ADMIN 전용 갱신 경로를 사용한다.
     */
    @PutMapping("/admin/appearance")
    public ResponseDataDTO<ClubAppearanceResponse> update(
            @PathVariable Long clubId,
            @Valid @RequestBody UpdateClubAppearanceRequest request,
            UserContext context) {
        return ResponseDataDTO.of(
                appearanceService.update(clubId, context.getUserKey(), request), "모임 테마 저장 성공");
    }
}
