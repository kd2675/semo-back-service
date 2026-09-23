package semo.back.service.feature.profile.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.notification.biz.NotificationPreferenceService;
import semo.back.service.feature.profile.biz.PersonalWithdrawalService;

import web.common.core.response.base.dto.ResponseDataDTO;

@RestController
@RequirePrincipalRole
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/profile")
public class AccountSettingsController {
    private final NotificationPreferenceService notifications;
    private final PersonalWithdrawalService withdrawal;

    public record NotificationUpdate(@NotNull Boolean enabled) {}

    public record WithdrawalRequest(boolean confirmed) {}

    @GetMapping("/notification-settings")
    public ResponseDataDTO<NotificationPreferenceService.Settings> getNotifications(
            UserContext context, @RequestParam(required = false) Long clubId) {
        return ResponseDataDTO.of(notifications.get(userKey(context), clubId), "알림 수신 설정 조회 성공");
    }

    @PutMapping("/notification-settings")
    public ResponseDataDTO<NotificationPreferenceService.Settings> updateNotifications(
            UserContext context,
            @RequestParam(required = false) Long clubId,
            @Valid @RequestBody NotificationUpdate body) {
        return ResponseDataDTO.of(
                notifications.update(userKey(context), clubId, body.enabled()), "알림 수신 설정 저장 성공");
    }

    @GetMapping("/withdrawal")
    public ResponseDataDTO<PersonalWithdrawalService.Summary> getWithdrawal(UserContext context) {
        return ResponseDataDTO.of(withdrawal.summary(userKey(context)), "세모동 탈퇴 안내 조회 성공");
    }

    @PostMapping("/withdrawal")
    public ResponseDataDTO<Boolean> withdraw(
            UserContext context, @RequestBody WithdrawalRequest body) {
        withdrawal.withdraw(userKey(context), body.confirmed());

        return ResponseDataDTO.of(true, "세모동 탈퇴 완료");
    }

    private String userKey(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return context.getUserKey();
    }
}
