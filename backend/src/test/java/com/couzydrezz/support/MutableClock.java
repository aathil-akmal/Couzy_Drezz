package com.couzydrezz.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Deterministic clock for expiry, throttle and cache tests. */
public class MutableClock extends Clock {

    private Instant current;

    public MutableClock(Instant start) {
        this.current = start;
    }

    public void advance(Duration duration) {
        this.current = this.current.plus(duration);
    }

    public void set(Instant instant) {
        this.current = instant;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return current;
    }
}
