package com.couzydrezz.user.api;

/** Minimal mutable account state checked by the JWT filter through a 60-second cache. */
public record UserStateView(Long userId, String status, int tokenVersion) {

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }
}
