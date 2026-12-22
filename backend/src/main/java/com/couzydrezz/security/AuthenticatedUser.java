package com.couzydrezz.security;

import java.time.Instant;
import java.util.List;

/** Principal placed in the security context by the JWT filter. */
public record AuthenticatedUser(
        long userId,
        List<String> roles,
        int tokenVersion,
        String tokenId,
        Instant expiresAt) {

    public AuthenticatedUser {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
