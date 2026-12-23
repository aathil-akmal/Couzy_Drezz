package com.couzydrezz.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class LoginThrottleEvictionTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-22T10:00:00Z"));

    @Test
    void expired_keys_are_evicted_when_the_window_has_passed() {
        LoginThrottle throttle = new LoginThrottle(clock, properties());
        throttle.recordFailure("10.0.0.1", "one@example.com");
        throttle.recordFailure("10.0.0.2", "two@example.com");
        assertThat(throttle.trackedKeys()).isEqualTo(2);

        clock.advance(Duration.ofMinutes(16));
        throttle.recordFailure("10.0.0.3", "three@example.com");

        assertThat(throttle.trackedKeys()).isEqualTo(1);
    }

    @Test
    void tracked_keys_stay_bounded_and_evict_the_oldest_when_full() {
        LoginThrottle throttle = new LoginThrottle(clock, properties(), 2);
        for (int attempt = 1; attempt <= 5; attempt++) {
            throttle.recordFailure("10.0.0.1", "blocked@example.com");
        }
        assertThat(throttle.retryAfterSeconds("10.0.0.1", "blocked@example.com")).isPresent();

        throttle.recordFailure("10.0.0.2", "second@example.com");
        throttle.recordFailure("10.0.0.3", "third@example.com");

        assertThat(throttle.trackedKeys()).isEqualTo(2);
        assertThat(throttle.retryAfterSeconds("10.0.0.1", "blocked@example.com")).isEmpty();
    }

    private static AuthProperties properties() {
        return new AuthProperties(
                "couzy-drezz-api",
                "couzy-drezz-web",
                "unit-test-signing-key-with-at-least-32-bytes",
                "k1",
                "",
                "",
                Duration.ofMinutes(15),
                Duration.ofDays(14),
                Duration.ofMinutes(30),
                Duration.ofSeconds(60),
                false,
                4,
                5,
                Duration.ofMinutes(15),
                3,
                10,
                Duration.ofHours(1),
                "http://localhost:5173");
    }
}
