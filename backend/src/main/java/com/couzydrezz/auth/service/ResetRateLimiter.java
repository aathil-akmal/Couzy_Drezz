package com.couzydrezz.auth.service;

import com.couzydrezz.config.AuthProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * In-memory fixed-window limits for forgot-password: three requests per email
 * address per hour and ten per IP address per hour (Sections 7.2 and 8.5).
 */
@Component
public class ResetRateLimiter {

    private final Clock clock;
    private final int emailLimit;
    private final int ipLimit;
    private final Duration window;
    private final Map<String, WindowCounter> byEmail = new HashMap<>();
    private final Map<String, WindowCounter> byIp = new HashMap<>();

    public ResetRateLimiter(Clock clock, AuthProperties properties) {
        this.clock = clock;
        this.emailLimit = properties.resetEmailLimit() <= 0 ? 3 : properties.resetEmailLimit();
        this.ipLimit = properties.resetIpLimit() <= 0 ? 10 : properties.resetIpLimit();
        this.window = properties.resetWindow() == null ? Duration.ofHours(1) : properties.resetWindow();
    }

    /**
     * Checks both budgets and records the request when allowed.
     *
     * @return Retry-After seconds when either budget is exhausted
     */
    public synchronized Optional<Long> tryAcquire(String email, String ip) {
        Instant now = clock.instant();
        WindowCounter emailCounter = currentWindow(byEmail, email, now);
        WindowCounter ipCounter = currentWindow(byIp, ip, now);
        if (emailCounter.count >= emailLimit) {
            return Optional.of(retryAfter(emailCounter, now));
        }
        if (ipCounter.count >= ipLimit) {
            return Optional.of(retryAfter(ipCounter, now));
        }
        emailCounter.count += 1;
        ipCounter.count += 1;
        return Optional.empty();
    }

    public synchronized void clear() {
        byEmail.clear();
        byIp.clear();
    }

    private WindowCounter currentWindow(Map<String, WindowCounter> counters, String key, Instant now) {
        WindowCounter existing = counters.get(key);
        if (existing == null || !now.isBefore(existing.windowStart.plus(window))) {
            WindowCounter fresh = new WindowCounter(now, 0);
            counters.put(key, fresh);
            return fresh;
        }
        return existing;
    }

    private long retryAfter(WindowCounter counter, Instant now) {
        Duration remaining = Duration.between(now, counter.windowStart.plus(window));
        if (remaining.isNegative() || remaining.isZero()) {
            return 1;
        }
        return Math.max(1, (remaining.toMillis() + 999) / 1000);
    }

    private static final class WindowCounter {
        private final Instant windowStart;
        private int count;

        private WindowCounter(Instant windowStart, int count) {
            this.windowStart = windowStart;
            this.count = count;
        }
    }
}
