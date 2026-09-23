package semo.back.service.feature.clubfeature.act;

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

import semo.back.service.feature.clubfeature.biz.ClubSetupService;
import semo.back.service.feature.clubfeature.vo.ApplyClubStarterRequest;
import semo.back.service.feature.clubfeature.vo.ClubSetupResponse;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}/admin/setup")
public class ClubSetupController {
    private final ClubSetupService clubSetupService;

    @GetMapping
    public ResponseDataDTO<ClubSetupResponse> getSetup(
            @PathVariable Long clubId, UserContext userContext) {
        return ResponseDataDTO.of(
                clubSetupService.getSetup(clubId, userContext.getUserKey()), "시작 안내 조회 성공");
    }

    @PutMapping
    public ResponseDataDTO<ClubSetupResponse> applyStarter(
            @PathVariable Long clubId,
            @Valid @RequestBody ApplyClubStarterRequest request,
            UserContext userContext) {
        return ResponseDataDTO.of(
                clubSetupService.applyStarter(
                        clubId, userContext.getUserKey(), request.starterKey()),
                "시작 구성 저장 성공");
    }
}
