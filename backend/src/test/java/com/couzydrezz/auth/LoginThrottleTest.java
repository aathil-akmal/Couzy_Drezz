package com.couzydrezz.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.auth.service.LoginThrottle;
import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class LoginThrottleTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-22T10:00:00Z"));
    private final LoginThrottle throttle = new LoginThrottle(clock, properties());

    @Test
    void five_failures_in_fifteen_minutes_trigger_retry_after() {
        for (int attempt = 1; attempt <= 5; attempt++) {
            assertThat(throttle.retryAfterSeconds("10.0.0.1", "user@example.com")).isEmpty();
            throttle.recordFailure("10.0.0.1", "user@example.com");
        }

        assertThat(throttle.retryAfterSeconds("10.0.0.1", "user@example.com")).contains(900L);
        clock.advance(Duration.ofMinutes(14));
        assertThat(throttle.retryAfterSeconds("10.0.0.1", "user@example.com")).contains(60L);
        clock.advance(Duration.ofMinutes(1).plusSeconds(1));
        assertThat(throttle.retryAfterSeconds("10.0.0.1", "user@example.com")).isEmpty();
    }

    @Test
    void counters_are_isolated_per_ip_and_email_and_cleared_on_success() {
        for (int attempt = 1; attempt <= 5; attempt++) {
            throttle.recordFailure("10.0.0.1", "user@example.com");
        }

        assertThat(throttle.retryAfterSeconds("10.0.0.2", "user@example.com")).isEmpty();
        assertThat(throttle.retryAfterSeconds("10.0.0.1", "other@example.com")).isEmpty();

        throttle.reset("10.0.0.1", "user@example.com");
        assertThat(throttle.retryAfterSeconds("10.0.0.1", "user@example.com")).isEmpty();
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
