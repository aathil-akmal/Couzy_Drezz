package com.couzydrezz.user.dto;

import com.couzydrezz.user.api.UserCredentials;
import java.time.Instant;
import java.util.List;

/** Customer profile body; never carries the password hash. */
public record ProfileResponse(
        Long id,
        String email,
        String firstName,
        String lastName,
        String phone,
        List<String> roles,
        Instant createdAt) {

    public static ProfileResponse from(UserCredentials credentials) {
        return new ProfileResponse(
                credentials.id(),
                credentials.email(),
                credentials.firstName(),
                credentials.lastName(),
                credentials.phone(),
                credentials.roles(),
                credentials.createdAt());
    }
}
