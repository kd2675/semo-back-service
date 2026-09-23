package semo.back.service.feature.notification.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import semo.back.service.database.pub.repository.ProfilePushSubscriptionRepository;

@Slf4j
@Component
@RequiredArgsConstructor
public class ProfilePushWorker {
    private final WebPushTransport transport;
    private final ProfilePushSubscriptionRepository subscriptions;
    private final ProfilePushService service;

    @Scheduled(
            initialDelayString = "${semo.push.initial-delay-ms:60000}",
            fixedDelayString = "${semo.push.poll-ms:30000}")
    public void sendPending() {
        if (!transport.configured()) {
            return;
        }

        for (Long id :
                subscriptions.due(LocalDateTime.now(ZoneId.of("UTC")), PageRequest.of(0, 50))) {
            try {
                service.deliver(id);
            } catch (RuntimeException error) {
                log.warn(
                        "Push subscription processing failed: subscriptionId={}, errorType={}",
                        id,
                        error.getClass().getSimpleName());
            }
        }
    }
}
