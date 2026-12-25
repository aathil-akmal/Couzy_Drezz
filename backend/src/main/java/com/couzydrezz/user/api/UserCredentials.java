package com.couzydrezz.user.api;

import java.time.Instant;
import java.util.List;

/**
 * Published view of an account used by the auth module. It carries the password
 * hash only for credential verification; it is never serialised by a controller.
 */
public record UserCredentials(
        Long id,
        String email,
        String passwordHash,
        String firstName,
        String lastName,
        String phone,
        String status,
        int tokenVersion,
        List<String> roles,
        Instant createdAt) {

    public UserCredentials {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
