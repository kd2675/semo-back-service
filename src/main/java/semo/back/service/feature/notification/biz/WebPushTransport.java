package semo.back.service.feature.notification.biz;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.Security;
import java.time.Duration;

import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import semo.back.service.database.pub.entity.ProfilePushSubscription;

@Component
public class WebPushTransport {
    private final HttpClient client =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();
    private final String publicKey;
    private final PreparedPushService service;

    public WebPushTransport(
            @Value("${semo.push.public-key:}") String publicKey,
            @Value("${semo.push.private-key:}") String privateKey,
            @Value("${semo.push.subject:}") String subject)
            throws Exception {
        this.publicKey = publicKey;

        if (publicKey.isBlank() || privateKey.isBlank() || subject.isBlank()) {
            service = null;

            return;
        }

        if (Security.getProvider("BC") == null) {
            Security.addProvider(new BouncyCastleProvider());
        }

        service = new PreparedPushService(publicKey, privateKey, subject);
    }

    private static final class PreparedPushService extends PushService {
        PreparedPushService(String publicKey, String privateKey, String subject)
                throws java.security.GeneralSecurityException {
            super(publicKey, privateKey, subject);
        }

        nl.martijndwars.webpush.HttpRequest prepare(Notification notification) throws Exception {
            return super.prepareRequest(notification, Encoding.AES128GCM);
        }
    }

    public boolean configured() {
        return service != null;
    }

    public String publicKey() {
        return configured() ? publicKey : "";
    }

    public int send(ProfilePushSubscription subscription) throws Exception {
        return sendPayload(
                subscription,
                "{\"title\":\"세모동\",\"body\":\"새 소식이 도착했어요. 알림함에서 확인해주세요.\",\"url\":\"/notifications\"}");
    }

    public int send(
            ProfilePushSubscription subscription,
            semo.back.service.database.pub.entity.ClubNotification source)
            throws Exception {
        return sendPayload(subscription, promotionPayload(source));
    }

    static String promotionPayload(semo.back.service.database.pub.entity.ClubNotification source) {
        if (source.getClubId() == null
                || source.getClubId() < 1
                || source.getResourceId() == null
                || source.getResourceId() < 1) {
            return "{\"url\":\"/notifications\"}";
        }

        return "{\"type\":\"SCHEDULE_WAITLIST_PROMOTED\",\"notificationId\":"
                + source.getClubNotificationId()
                + ",\"url\":\"/clubs/"
                + source.getClubId()
                + "/schedule/"
                + source.getResourceId()
                + "\"}";
    }

    private int sendPayload(ProfilePushSubscription subscription, String payload) throws Exception {
        // Never expose private club titles on a lock screen or a signed-out shared device.
        var notification =
                new Notification(
                        subscription.getEndpoint(),
                        subscription.getP256dh(),
                        subscription.getAuthKey(),
                        payload);
        var prepared = service.prepare(notification);
        var request =
                HttpRequest.newBuilder(URI.create(subscription.getEndpoint()))
                        .timeout(Duration.ofSeconds(8));

        prepared.getHeaders().forEach(request::header);

        return client.send(
                        request.POST(HttpRequest.BodyPublishers.ofByteArray(prepared.getBody()))
                                .build(),
                        HttpResponse.BodyHandlers.discarding())
                .statusCode();
    }
}
