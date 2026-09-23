package semo.back.service.feature.notification.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.notification.biz.ProfilePushService;

import web.common.core.response.base.dto.ResponseDataDTO;

@RestController
@RequirePrincipalRole
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/notifications/push")
public class ProfilePushController {
    private final ProfilePushService service;

    @GetMapping
    public ResponseDataDTO<ProfilePushService.Configuration> configuration(UserContext context) {
        key(context);

        return ResponseDataDTO.of(service.configuration(), "기기 알림 설정 조회 성공");
    }

    @PostMapping("/status")
    public ResponseDataDTO<ProfilePushService.DeviceStatus> status(
            UserContext context, @Valid @RequestBody ProfilePushService.DeviceRequest request) {
        return ResponseDataDTO.of(
                service.status(key(context), request.endpoint()), "기기 알림 상태 조회 성공");
    }

    @PutMapping
    public ResponseDataDTO<Boolean> subscribe(
            UserContext context,
            @Valid @RequestBody ProfilePushService.SubscriptionRequest request) {
        return ResponseDataDTO.of(service.subscribe(key(context), request), "기기 알림 연결 성공");
    }

    @PostMapping("/unsubscribe")
    public ResponseDataDTO<Boolean> unsubscribe(
            UserContext context, @Valid @RequestBody ProfilePushService.DeviceRequest request) {
        return ResponseDataDTO.of(
                service.unsubscribe(key(context), request.endpoint()), "기기 알림 해제 성공");
    }

    private String key(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return context.getUserKey();
    }
}
