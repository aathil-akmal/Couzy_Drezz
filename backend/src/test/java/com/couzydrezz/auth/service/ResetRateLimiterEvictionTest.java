package com.couzydrezz.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ResetRateLimiterEvictionTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-22T10:00:00Z"));

    @Test
    void expired_email_and_ip_windows_are_evicted_after_the_window_passes() {
        ResetRateLimiter limiter = new ResetRateLimiter(clock, properties());
        assertThat(limiter.tryAcquire("one@example.com", "10.0.0.1")).isEmpty();
        assertThat(limiter.trackedEmailKeys()).isEqualTo(1);
        assertThat(limiter.trackedIpKeys()).isEqualTo(1);

        clock.advance(Duration.ofHours(1).plusSeconds(1));
        assertThat(limiter.tryAcquire("two@example.com", "10.0.0.2")).isEmpty();

        assertThat(limiter.trackedEmailKeys()).isEqualTo(1);
        assertThat(limiter.trackedIpKeys()).isEqualTo(1);
    }

    @Test
    void tracked_email_and_ip_maps_stay_bounded_when_requests_rotate() {
        ResetRateLimiter limiter = new ResetRateLimiter(clock, properties(), 2);

        assertThat(limiter.tryAcquire("one@example.com", "10.0.0.1")).isEmpty();
        assertThat(limiter.tryAcquire("two@example.com", "10.0.0.2")).isEmpty();
        assertThat(limiter.tryAcquire("three@example.com", "10.0.0.3")).isEmpty();

        assertThat(limiter.trackedEmailKeys()).isEqualTo(2);
        assertThat(limiter.trackedIpKeys()).isEqualTo(2);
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
