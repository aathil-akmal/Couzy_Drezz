package com.couzydrezz.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.auth.service.ResetRateLimiter;
import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ResetRateLimiterTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-22T10:00:00Z"));
    private final ResetRateLimiter limiter = new ResetRateLimiter(clock, properties());

    @Test
    void allows_three_requests_per_email_per_hour_then_429_with_retry_after() {
        for (int attempt = 1; attempt <= 3; attempt++) {
            assertThat(limiter.tryAcquire("user@example.com", "10.0.0." + attempt)).isEmpty();
        }
        assertThat(limiter.tryAcquire("user@example.com", "10.0.1.1")).contains(3600L);

        clock.advance(Duration.ofHours(1).plusSeconds(1));
        assertThat(limiter.tryAcquire("user@example.com", "10.0.1.1")).isEmpty();
    }

    @Test
    void allows_ten_requests_per_ip_per_hour_across_emails() {
        for (int attempt = 1; attempt <= 10; attempt++) {
            assertThat(limiter.tryAcquire("user" + attempt + "@example.com", "10.0.0.1")).isEmpty();
        }
        assertThat(limiter.tryAcquire("user11@example.com", "10.0.0.1")).contains(3600L);
        assertThat(limiter.tryAcquire("user12@example.com", "10.0.0.2")).isEmpty();
    }

    @Test
    void ip_budget_exhausted_does_not_consume_email_counter() {
        for (int attempt = 1; attempt <= 10; attempt++) {
            assertThat(limiter.tryAcquire("user" + attempt + "@example.com", "10.0.0.1")).isEmpty();
        }
        assertThat(limiter.tryAcquire("fresh@example.com", "10.0.0.1")).contains(3600L);
        // The email counter was not incremented by the rejected IP-limited request.
        assertThat(limiter.tryAcquire("fresh@example.com", "10.0.0.2")).isEmpty();
        assertThat(limiter.tryAcquire("fresh@example.com", "10.0.0.3")).isEmpty();
        assertThat(limiter.tryAcquire("fresh@example.com", "10.0.0.4")).isEmpty();
        assertThat(limiter.tryAcquire("fresh@example.com", "10.0.0.5")).contains(3600L);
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
