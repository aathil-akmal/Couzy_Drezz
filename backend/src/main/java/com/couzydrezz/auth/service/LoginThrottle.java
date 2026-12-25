package com.couzydrezz.auth.service;

import com.couzydrezz.config.AuthProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * In-memory login-failure throttle keyed per (IP, email) (Section 8.3).
 * Five failures within fifteen minutes produce 429 RATE_LIMITED with a
 * Retry-After value computed from the oldest failure still in the window.
 * Expired keys are swept periodically and the map is capped so rotating
 * emails or IPs cannot grow memory without bound.
 */
@Component
public class LoginThrottle {

    private static final int DEFAULT_MAX_KEYS = 10_000;
    private static final int SWEEP_EVERY_WRITES = 256;

    private final Clock clock;
    private final int maxFailures;
    private final Duration window;
    private final int maxKeys;
    private final Map<String, Deque<Instant>> failures = new LinkedHashMap<>(16, 0.75f, true);
    private Instant lastSweepAt;
    private int writesSinceSweep;

    @Autowired
    public LoginThrottle(Clock clock, AuthProperties properties) {
        this(clock, properties, DEFAULT_MAX_KEYS);
    }

    LoginThrottle(Clock clock, AuthProperties properties, int maxKeys) {
        this.clock = clock;
        this.maxFailures = properties.loginMaxFailures() <= 0 ? 5 : properties.loginMaxFailures();
        this.window = properties.loginWindow() == null ? Duration.ofMinutes(15) : properties.loginWindow();
        this.maxKeys = Math.max(1, maxKeys);
        this.lastSweepAt = clock.instant();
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
        if (sweepDue(now)) {
            evictExpired(now);
            writesSinceSweep = 0;
            lastSweepAt = now;
        }
        Deque<Instant> timestamps = failures.get(key);
        if (timestamps == null) {
            trimToCapacity();
            timestamps = new ArrayDeque<>();
            failures.put(key, timestamps);
        }
        prune(timestamps, now);
        timestamps.addLast(now);
        writesSinceSweep += 1;
    }

    public synchronized void reset(String ip, String email) {
        failures.remove(key(ip, email));
    }

    public synchronized void clear() {
        failures.clear();
        writesSinceSweep = 0;
        lastSweepAt = clock.instant();
    }

    int trackedKeys() {
        return failures.size();
    }

    private boolean sweepDue(Instant now) {
        return !now.isBefore(lastSweepAt.plus(window)) || writesSinceSweep >= SWEEP_EVERY_WRITES;
    }

    private void evictExpired(Instant now) {
        Iterator<Map.Entry<String, Deque<Instant>>> iterator = failures.entrySet().iterator();
        while (iterator.hasNext()) {
            Deque<Instant> timestamps = iterator.next().getValue();
            prune(timestamps, now);
            if (timestamps.isEmpty()) {
                iterator.remove();
            }
        }
    }

    private void trimToCapacity() {
        while (failures.size() >= maxKeys) {
            Iterator<Map.Entry<String, Deque<Instant>>> iterator = failures.entrySet().iterator();
            if (!iterator.hasNext()) {
                return;
            }
            iterator.next();
            iterator.remove();
        }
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
