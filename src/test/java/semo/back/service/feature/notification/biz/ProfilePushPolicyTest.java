package semo.back.service.feature.notification.biz;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import semo.back.service.common.exception.SemoException;

import static org.assertj.core.api.Assertions.*;

class ProfilePushPolicyTest {
    static Stream<String> unsafeEndpoints() {
        return Stream.of(
                "http://fcm.googleapis.com/push",
                "https://127.0.0.1/push",
                "https://fcm.googleapis.com.evil.test/push",
                "https://evil.test@fcm.googleapis.com/push",
                "https://web.push.apple.com:8443/push",
                "https://example.test/push",
                "file:///etc/hosts");
    }

    @ParameterizedTest
    @MethodSource("unsafeEndpoints")
    void subscription_untrustedEndpoint_rejectsBeforeNetwork(String endpoint) {
        assertThatThrownBy(() -> ProfilePushService.validateEndpoint(endpoint))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void quietHours_crossMidnight_respectsBothBoundaries() {
        assertThat(
                        java.util.stream.IntStream.range(0, 24)
                                .filter(hour -> ProfilePushService.quiet(hour, 22, 8))
                                .boxed()
                                .toList())
                .containsExactly(0, 1, 2, 3, 4, 5, 6, 7, 22, 23);
    }

    @Test
    void quietHours_sameStartAndEnd_doesNotMuteEntireDay() {
        assertThat(
                        java.util.stream.IntStream.range(0, 24)
                                .anyMatch(hour -> ProfilePushService.quiet(hour, 8, 8)))
                .isFalse();
    }
}
