package com.couzydrezz.auth.service;

import com.couzydrezz.config.AuthProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * In-memory login-failure throttle keyed per (IP, email) (Section 8.3).
 * Five failures within fifteen minutes produce 429 RATE_LIMITED with a
 * Retry-After value computed from the oldest failure still in the window.
 */
@Component
public class LoginThrottle {

    private final Clock clock;
    private final int maxFailures;
    private final Duration window;
    private final Map<String, Deque<Instant>> failures = new HashMap<>();

    public LoginThrottle(Clock clock, AuthProperties properties) {
        this.clock = clock;
        this.maxFailures = properties.loginMaxFailures() <= 0 ? 5 : properties.loginMaxFailures();
        this.window = properties.loginWindow() == null ? Duration.ofMinutes(15) : properties.loginWindow();
    }

    /** Returns Retry-After seconds when the key is currently blocked. */
    public synchronized Optional<Long> retryAfterSeconds(String ip, String email) {
        String key = key(ip, email);
        Deque<Instant> timestamps = failures.get(key);
        if (timestamps == null) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        prune(timestamps, now);
        if (timestamps.isEmpty()) {
            failures.remove(key);
            return Optional.empty();
        }
        if (timestamps.size() < maxFailures) {
            return Optional.empty();
        }
        Duration remaining = Duration.between(now, timestamps.peekFirst().plus(window));
        return Optional.of(toRetryAfter(remaining));
    }

    public synchronized void recordFailure(String ip, String email) {
        String key = key(ip, email);
        Instant now = clock.instant();
        Deque<Instant> timestamps = failures.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        prune(timestamps, now);
        timestamps.addLast(now);
    }

    public synchronized void reset(String ip, String email) {
        failures.remove(key(ip, email));
    }

    public synchronized void clear() {
        failures.clear();
    }

    private void prune(Deque<Instant> timestamps, Instant now) {
        Instant cutoff = now.minus(window);
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.pollFirst();
        }
    }

    private static String key(String ip, String email) {
        return (ip == null ? "" : ip) + "|" + (email == null ? "" : email);
    }

    static long toRetryAfter(Duration remaining) {
        if (remaining.isNegative() || remaining.isZero()) {
            return 1;
        }
        return Math.max(1, (remaining.toMillis() + 999) / 1000);
    }
}
