package com.couzydrezz.auth.service;

import com.couzydrezz.config.AuthProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * In-memory fixed-window limits for forgot-password: three requests per email
 * address per hour and ten per IP address per hour (Sections 7.2 and 8.5).
 * Expired windows are swept periodically and both maps are capped so rotating
 * emails or IPs cannot grow memory without bound.
 */
@Component
public class ResetRateLimiter {

    private static final int DEFAULT_MAX_KEYS = 10_000;
    private static final int SWEEP_EVERY_WRITES = 256;

    private final Clock clock;
    private final int emailLimit;
    private final int ipLimit;
    private final Duration window;
    private final int maxKeys;
    private final Map<String, WindowCounter> byEmail = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<String, WindowCounter> byIp = new LinkedHashMap<>(16, 0.75f, true);
    private Instant lastSweepAt;
    private int writesSinceSweep;

    @Autowired
    public ResetRateLimiter(Clock clock, AuthProperties properties) {
        this(clock, properties, DEFAULT_MAX_KEYS);
    }

    ResetRateLimiter(Clock clock, AuthProperties properties, int maxKeys) {
        this.clock = clock;
        this.emailLimit = properties.resetEmailLimit() <= 0 ? 3 : properties.resetEmailLimit();
        this.ipLimit = properties.resetIpLimit() <= 0 ? 10 : properties.resetIpLimit();
        this.window = properties.resetWindow() == null ? Duration.ofHours(1) : properties.resetWindow();
        this.maxKeys = Math.max(1, maxKeys);
        this.lastSweepAt = clock.instant();
    }

    /**
     * Checks both budgets and records the request when allowed.
     *
     * @return Retry-After seconds when either budget is exhausted
     */
    public synchronized Optional<Long> tryAcquire(String email, String ip) {
        Instant now = clock.instant();
        if (sweepDue(now)) {
            evictExpired(byEmail, now);
            evictExpired(byIp, now);
            writesSinceSweep = 0;
            lastSweepAt = now;
        }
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
        writesSinceSweep += 1;
        return Optional.empty();
    }

    public synchronized void clear() {
        byEmail.clear();
        byIp.clear();
        writesSinceSweep = 0;
        lastSweepAt = clock.instant();
    }

    int trackedEmailKeys() {
        return byEmail.size();
    }

    int trackedIpKeys() {
        return byIp.size();
    }

    private boolean sweepDue(Instant now) {
        return !now.isBefore(lastSweepAt.plus(window)) || writesSinceSweep >= SWEEP_EVERY_WRITES;
    }

    private void evictExpired(Map<String, WindowCounter> counters, Instant now) {
        Iterator<Map.Entry<String, WindowCounter>> iterator = counters.entrySet().iterator();
        while (iterator.hasNext()) {
            WindowCounter counter = iterator.next().getValue();
            if (!now.isBefore(counter.windowStart.plus(window))) {
                iterator.remove();
            }
        }
    }

    private WindowCounter currentWindow(Map<String, WindowCounter> counters, String key, Instant now) {
        WindowCounter existing = counters.get(key);
        if (existing == null || !now.isBefore(existing.windowStart.plus(window))) {
            if (existing == null) {
                trimToCapacity(counters);
            }
            WindowCounter fresh = new WindowCounter(now, 0);
            counters.put(key, fresh);
            return fresh;
        }
        return existing;
    }

    private void trimToCapacity(Map<String, WindowCounter> counters) {
        while (counters.size() >= maxKeys) {
            Iterator<Map.Entry<String, WindowCounter>> iterator = counters.entrySet().iterator();
            if (!iterator.hasNext()) {
                return;
            }
            iterator.next();
            iterator.remove();
        }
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
