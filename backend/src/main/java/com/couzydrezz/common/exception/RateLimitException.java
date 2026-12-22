package com.couzydrezz.common.exception;

import org.springframework.http.HttpStatus;

/** 429 RATE_LIMITED carrying the Retry-After value in seconds (Sections 7.2 and 8.3). */
public class RateLimitException extends ApiException {

    private final long retryAfterSeconds;

    public RateLimitException(long retryAfterSeconds) {
        super(
                HttpStatus.TOO_MANY_REQUESTS,
                "RATE_LIMITED",
                "Too many requests",
                "Too many attempts. Please try again later.");
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
