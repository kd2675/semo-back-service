package semo.back.service.feature.profile.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.profile.biz.ProfileUserService;
import semo.back.service.feature.profile.biz.PersonalSpaceService;
import semo.back.service.feature.profile.biz.PersonalShowcaseService;
import semo.back.service.feature.profile.biz.PersonalBadgeReceiptService;
import semo.back.service.feature.profile.vo.ShowcaseContracts.*;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.*;
import semo.back.service.feature.profile.vo.ProfileSummaryResponse;
import semo.back.service.feature.profile.vo.ActivityRegion;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/profile")
@RequiredArgsConstructor
public class ProfileController {
    private final ProfileUserService profileUserService;
    private final PersonalSpaceService personalSpace;
    private final PersonalShowcaseService showcase;
    private final PersonalBadgeReceiptService badgeReceipts;

    @GetMapping("/badges/unseen")
    public ResponseDataDTO<RecordPage<Challenge>> getUnseenBadges(UserContext context) {
        return ResponseDataDTO.of(badgeReceipts.unseen(requireUserKey(context)), "새 트로피 조회 성공");
    }

    @PutMapping("/badges/seen")
    public ResponseDataDTO<RecordPage<Challenge>> acknowledgeBadges(
            UserContext context, @Valid @RequestBody BadgeAcknowledgement body) {
        return ResponseDataDTO.of(
                badgeReceipts.acknowledge(requireUserKey(context), body), "트로피 확인 성공");
    }

    @GetMapping("/showcase")
    public ResponseDataDTO<ShowcaseSettings> getShowcase(UserContext context) {
        return ResponseDataDTO.of(showcase.getSettings(requireUserKey(context)), "트로피 전시 조회 성공");
    }

    @PutMapping("/showcase")
    public ResponseDataDTO<ShowcaseSettings> updateShowcase(
            UserContext context, @Valid @RequestBody UpdateShowcase body) {
        return ResponseDataDTO.of(
                showcase.updateSettings(requireUserKey(context), body), "트로피 전시 저장 성공");
    }

    @ModelAttribute
    public void preventPersonalResponseCaching(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/next-actions")
    public ResponseDataDTO<
                    java.util.List<
                            semo.back.service.feature.profile.biz.PersonalSpaceService.NextAction>>
            nextActions(UserContext context) {
        return ResponseDataDTO.of(
                personalSpace.getNextActions(requireUserKey(context)), "내 할 일 조회 성공");
    }

    @GetMapping("/space")
    public ResponseDataDTO<Overview> getSpace(UserContext userContext) {
        return ResponseDataDTO.of(
                personalSpace.getOverview(requireUserKey(userContext)), "내 공간 조회 성공");
    }

    @GetMapping("/activity")
    public ResponseDataDTO<RecordPage<Activity>> getActivity(
            UserContext userContext, @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                personalSpace.getActivity(requireUserKey(userContext), page), "내 활동 기록 조회 성공");
    }

    @GetMapping("/join-requests")
    public ResponseDataDTO<RecordPage<PendingJoin>> getPendingJoins(
            UserContext userContext, @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                personalSpace.getPendingJoins(requireUserKey(userContext), page), "내 가입 신청 조회 성공");
    }

    @GetMapping("/recognitions")
    public ResponseDataDTO<RecordPage<Recognition>> getRecognitions(
            UserContext userContext, @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                personalSpace.getRecognitions(requireUserKey(userContext), page),
                "내 자격·수료 기록 조회 성공");
    }

    @PutMapping("/activity-region")
    public ResponseDataDTO<ProfileSummaryResponse> updateActivityRegion(
            UserContext context, @Valid @RequestBody ActivityRegion body) {
        return ResponseDataDTO.of(
                profileUserService.updateActivityRegion(requireUserKey(context), body),
                "활동지역 저장 성공");
    }

    @PutMapping
    public ResponseDataDTO<ProfileSummaryResponse> updateProfile(
            UserContext userContext, @Valid @RequestBody UpdateProfile body) {
        return ResponseDataDTO.of(
                profileUserService.updateProfile(requireUserKey(userContext), body), "프로필 수정 성공");
    }

    @GetMapping("/summary")
    public ResponseDataDTO<ProfileSummaryResponse> getProfileSummary(UserContext userContext) {
        String userKey = requireUserKey(userContext);

        return ResponseDataDTO.of(profileUserService.getProfileSummary(userKey), "프로필 요약 조회 성공");
    }

    @PostMapping("/initialize")
    public ResponseDataDTO<ProfileSummaryResponse> initializeProfile(UserContext userContext) {
        String userKey = requireUserKey(userContext);

        return ResponseDataDTO.of(
                profileUserService.initializeProfile(userKey, userContext.getUserName()),
                "프로필 초기화 성공");
    }

    private String requireUserKey(UserContext userContext) {
        if (userContext == null || !StringUtils.hasText(userContext.getUserKey())) {
            throw new SemoException.UnauthorizedException("Login required");
        }

        return userContext.getUserKey();
    }
}
