package semo.back.service.database.pub.entity;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "profile_push_subscription")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ProfilePushSubscription {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long profilePushSubscriptionId;

    @Column(nullable = false)
    private Long profileId;

    @Column(nullable = false, unique = true, length = 64)
    private String endpointHash;

    @Column(nullable = false, length = 2000)
    private String endpoint;

    @Column(nullable = false, length = 200)
    private String p256dh;

    @Column(nullable = false, length = 100)
    private String authKey;

    @Column(nullable = false)
    private long lastNotificationId;

    @Column(nullable = false)
    private int quietStart;

    @Column(nullable = false)
    private int quietEnd;

    @Column(nullable = false, length = 80)
    private String timezone;

    @Column(nullable = false)
    private LocalDateTime nextAttemptAt;

    public void advance(long id) {
        lastNotificationId = id;
    }

    public void retryAt(LocalDateTime value) {
        nextAttemptAt = value;
    }

    public void settings(int start, int end, String zone) {
        quietStart = start;
        quietEnd = end;
        timezone = zone;
    }
}
