package semo.back.service.feature.notification.biz;

import org.junit.jupiter.api.Test;

import semo.back.service.database.pub.entity.ClubNotification;

class WebPushPayloadTest {
    @Test
    void promotionPayload_usesAuthenticatedEventRouteWithoutPrivateTitle() {
        var notification =
                ClubNotification.builder()
                        .clubNotificationId(10L)
                        .clubId(3L)
                        .resourceId(7L)
                        .title("비공개 모임명")
                        .message("비공개 본문")
                        .build();

        org.assertj.core.api.Assertions.assertThat(WebPushTransport.promotionPayload(notification))
                .isEqualTo(
                        "{\"type\":\"SCHEDULE_WAITLIST_PROMOTED\",\"notificationId\":10,\"url\":\"/clubs/3/schedule/7\"}");
    }
}
