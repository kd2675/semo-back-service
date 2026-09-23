package semo.back.service.feature.notification.biz;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;

import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ProfilePushSubscription;
import semo.back.service.database.pub.repository.*;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager")
public class ProfilePushService {
    private final ProfilePushSubscriptionRepository subscriptions;
    private final ProfilePushReceiptRepository receipts;
    private final ProfileUserRepository profiles;
    private final ClubNotificationRepository notifications;
    private final NotificationPreferenceService preferences;
    private final WebPushTransport transport;

    public record SubscriptionRequest(
            @NotBlank @Size(max = 2000) String endpoint,
            @NotBlank @Size(max = 200) String p256dh,
            @NotBlank @Size(max = 100) String auth,
            @Min(0) @Max(23) int quietStart,
            @Min(0) @Max(23) int quietEnd,
            @NotBlank @Size(max = 80) String timezone) {}

    public record DeviceRequest(@NotBlank @Size(max = 2000) String endpoint) {}

    public record Configuration(boolean available, String publicKey) {}

    public record DeviceStatus(boolean subscribed, int quietStart, int quietEnd, String timezone) {}

    public DeviceStatus status(String userKey, String endpoint) {
        var profile =
                profiles.findByUserKey(userKey)
                        .orElseThrow(() -> new SemoException.UnauthorizedException("로그인이 필요합니다."));

        return subscriptions
                .findByEndpointHash(hash(endpoint))
                .filter(s -> s.getProfileId().equals(profile.getProfileId()))
                .map(
                        s ->
                                new DeviceStatus(
                                        true, s.getQuietStart(), s.getQuietEnd(), s.getTimezone()))
                .orElse(new DeviceStatus(false, 22, 8, "Asia/Seoul"));
    }

    public Configuration configuration() {
        return new Configuration(transport.configured(), transport.publicKey());
    }

    public boolean subscribe(String userKey, SubscriptionRequest request) {
        if (!transport.configured()) {
            throw new SemoException.ConflictException("기기 알림 서비스를 준비 중입니다.");
        }
        validateEndpoint(request.endpoint());

        try {
            if (Base64.getUrlDecoder().decode(request.p256dh()).length != 65
                    || Base64.getUrlDecoder().decode(request.auth()).length != 16) {
                throw new IllegalArgumentException();
            }

            ZoneId.of(request.timezone());
        } catch (IllegalArgumentException | java.time.DateTimeException error) {
            throw new SemoException.ValidationException("기기 알림 정보가 올바르지 않습니다.");
        }

        var profile =
                profiles.findForUpdateByUserKey(userKey)
                        .orElseThrow(() -> new SemoException.UnauthorizedException("로그인이 필요합니다."));
        String hash = hash(request.endpoint());
        var existing = subscriptions.findByEndpointHash(hash);

        if (existing.isPresent() && !existing.get().getProfileId().equals(profile.getProfileId())) {
            throw new SemoException.ConflictException("이 기기의 기존 알림을 해제한 후 다시 연결해주세요.");
        }
        if (existing.isEmpty() && subscriptions.countByProfileId(profile.getProfileId()) >= 10) {
            throw new SemoException.ConflictException("기기는 최대 10개까지 연결할 수 있습니다.");
        }

        var subscription =
                existing.orElseGet(
                        () ->
                                ProfilePushSubscription.builder()
                                        .profileId(profile.getProfileId())
                                        .endpointHash(hash)
                                        .endpoint(request.endpoint())
                                        .p256dh(request.p256dh())
                                        .authKey(request.auth())
                                        .lastNotificationId(
                                                notifications.latestId(profile.getProfileId()))
                                        .nextAttemptAt(LocalDateTime.now(ZoneId.of("UTC")))
                                        .build());

        subscription.settings(request.quietStart(), request.quietEnd(), request.timezone());
        subscriptions.save(subscription);

        return true;
    }

    public boolean unsubscribe(String userKey, String endpoint) {
        var profile =
                profiles.findForUpdateByUserKey(userKey)
                        .orElseThrow(() -> new SemoException.UnauthorizedException("로그인이 필요합니다."));

        subscriptions
                .findByEndpointHash(hash(endpoint))
                .filter(s -> s.getProfileId().equals(profile.getProfileId()))
                .ifPresent(this::remove);

        return true;
    }

    /**
     * 푸시 구독 주소를 지원하는 HTTPS 제공자 주소로 제한한다.
     *
     * 처리 규칙: 허용 호스트·443 포트 조건을 확인하고 사용자 정보나 fragment가 포함된 주소를 거절한다.
     *
     * 주의: 사용자가 등록한 임의 주소로 서버가 요청을 보내지 않도록 전송 직전에도 적용한다.
     */
    public static void validateEndpoint(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost();
            boolean allowed =
                    Set.of(
                                            "fcm.googleapis.com",
                                            "updates.push.services.mozilla.com",
                                            "web.push.apple.com")
                                    .contains(host)
                            || (host != null && host.endsWith(".push.apple.com"));

            if (!"https".equals(uri.getScheme())
                    || !allowed
                    || uri.getUserInfo() != null
                    || uri.getFragment() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new SemoException.ValidationException("지원하는 브라우저의 푸시 주소가 아닙니다.");
        }
    }

    public static boolean quiet(int hour, int start, int end) {
        return start != end
                && (start < end ? hour >= start && hour < end : hour >= start || hour < end);
    }

    private static String hash(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private void remove(ProfilePushSubscription subscription) {
        receipts.deleteBySubscriptionId(subscription.getProfilePushSubscriptionId());
        subscriptions.delete(subscription);
    }

    /**
     * 구독별 미처리 알림을 수신 설정과 조용한 시간에 맞춰 푸시로 전달한다.
     *
     * 처리 규칙: 구독 잠금 아래 최근 미확인 알림을 처리하고 성공·건너뜀은 영수증으로 남기며 일시 실패는 재시도 시각을 늦춘다.
     *
     * 주의: 404·410 응답은 만료 구독으로 삭제하며 일정 대기 승급 알림은 상세 내용을 담아 전송한다.
     */
    public void deliver(Long id) {
        if (!transport.configured()) {
            return;
        }

        var subscription = subscriptions.lock(id).orElse(null);
        var now = LocalDateTime.now(ZoneId.of("UTC"));

        if (subscription == null || subscription.getNextAttemptAt().isAfter(now)) {
            return;
        }

        subscription.retryAt(now.plusMinutes(1));

        if (quiet(
                java.time.ZonedDateTime.now(ZoneId.of(subscription.getTimezone())).getHour(),
                subscription.getQuietStart(),
                subscription.getQuietEnd())) {
            return;
        }

        for (var notification :
                notifications.pendingPush(
                        subscription.getProfileId(),
                        subscription.getLastNotificationId(),
                        subscription.getProfilePushSubscriptionId(),
                        PageRequest.of(0, 20))) {
            if (notification.getReadAt() == null
                    && preferences.allows(subscription.getProfileId(), notification.getClubId())
                    && notification
                            .getCreateDate()
                            .isAfter(LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusDays(1))) {
                try {
                    validateEndpoint(subscription.getEndpoint());

                    int status =
                            "SCHEDULE_WAITLIST_PROMOTED".equals(notification.getNotificationType())
                                    ? transport.send(subscription, notification)
                                    : transport.send(subscription);

                    if (status == 404 || status == 410) {
                        remove(subscription);

                        return;
                    }

                    if (status < 200 || status >= 300) {
                        log.warn(
                                "Push delivery rejected: subscriptionId={}, status={}", id, status);
                        subscription.retryAt(now.plusMinutes(15));

                        return;
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    subscription.retryAt(now.plusMinutes(15));

                    return;
                } catch (Exception error) {
                    log.warn(
                            "Push delivery deferred: subscriptionId={}, errorType={}",
                            id,
                            error.getClass().getSimpleName());
                    subscription.retryAt(now.plusMinutes(15));

                    return;
                }
            }

            receipts.save(
                    semo.back.service.database.pub.entity.ProfilePushReceipt.builder()
                            .subscriptionId(subscription.getProfilePushSubscriptionId())
                            .notificationId(notification.getClubNotificationId())
                            .build());
        }
    }
}
