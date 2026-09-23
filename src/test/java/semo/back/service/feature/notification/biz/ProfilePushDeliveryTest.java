package semo.back.service.feature.notification.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import semo.back.service.database.pub.entity.ClubNotification;
import semo.back.service.database.pub.entity.ProfilePushSubscription;
import semo.back.service.database.pub.repository.ClubNotificationRepository;
import semo.back.service.database.pub.repository.ProfilePushReceiptRepository;
import semo.back.service.database.pub.repository.ProfilePushSubscriptionRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProfilePushDeliveryTest {
    @Mock ProfilePushSubscriptionRepository subscriptions;
    @Mock ProfilePushReceiptRepository receipts;
    @Mock ProfileUserRepository profiles;
    @Mock ClubNotificationRepository notifications;
    @Mock NotificationPreferenceService preferences;
    @Mock WebPushTransport transport;
    @InjectMocks ProfilePushService service;
    private ProfilePushSubscription subscription;

    @BeforeEach
    void setup() {
        subscription =
                ProfilePushSubscription.builder()
                        .profilePushSubscriptionId(1L)
                        .profileId(2L)
                        .endpoint("https://fcm.googleapis.com/test")
                        .timezone("UTC")
                        .quietStart(0)
                        .quietEnd(0)
                        .nextAttemptAt(LocalDateTime.now(ZoneId.of("UTC")).minusMinutes(1))
                        .build();

        when(transport.configured()).thenReturn(true);
        when(subscriptions.lock(1L)).thenReturn(Optional.of(subscription));
    }

    private void pending(boolean allowed) {
        ClubNotification notification = mock(ClubNotification.class);
        when(notification.getClubId()).thenReturn(3L);
        when(preferences.allows(2L, 3L)).thenReturn(allowed);
        when(notifications.pendingPush(eq(2L), eq(0L), eq(1L), any()))
                .thenReturn(List.of(notification));

        if (allowed) {
            when(notification.getCreateDate())
                    .thenReturn(LocalDateTime.now(ZoneId.of("Asia/Seoul")));
        }
    }

    @Test
    void delivery_failedTransport_doesNotConsumeNotification() throws Exception {
        pending(true);

        when(transport.send(subscription)).thenReturn(503);

        service.deliver(1L);

        verify(receipts, never()).save(any());
    }

    @Test
    void delivery_revokedDevice_removesSubscriptionAndReceipts() throws Exception {
        pending(true);

        when(transport.send(subscription)).thenReturn(410);

        service.deliver(1L);

        verify(subscriptions).delete(subscription);
        verify(receipts).deleteBySubscriptionId(1L);
    }

    @Test
    void delivery_disabledClubPreference_doesNotContactPushProvider() throws Exception {
        pending(false);
        service.deliver(1L);

        verify(transport, never()).send(any());
    }

    @Test
    void delivery_quietHour_keepsPendingNotificationsUntouched() {
        int hour = java.time.ZonedDateTime.now(ZoneId.of("UTC")).getHour();

        subscription.settings(hour, (hour + 1) % 24, "UTC");
        service.deliver(1L);
        verifyNoInteractions(notifications, receipts);
    }

    @Test
    void delivery_success_recordsReceipt() throws Exception {
        pending(true);

        when(transport.send(subscription)).thenReturn(201);

        service.deliver(1L);

        verify(receipts).save(any());
    }

    @Test
    void delivery_waitlistPromotion_sendsEventPayloadAndRecordsReceipt() throws Exception {
        ClubNotification notification = mock(ClubNotification.class);
        when(notification.getClubId()).thenReturn(3L);
        when(notification.getNotificationType()).thenReturn("SCHEDULE_WAITLIST_PROMOTED");
        when(notification.getCreateDate()).thenReturn(LocalDateTime.now(ZoneId.of("Asia/Seoul")));
        when(notifications.pendingPush(eq(2L), eq(0L), eq(1L), any()))
                .thenReturn(List.of(notification));
        when(preferences.allows(2L, 3L)).thenReturn(true);
        when(transport.send(subscription, notification)).thenReturn(201);

        service.deliver(1L);

        verify(receipts).save(any());
    }
}
