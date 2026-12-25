package com.couzydrezz.auth.dto;

import com.couzydrezz.user.api.UserCredentials;
import java.util.List;

/** Public user summary included in auth responses; never contains password data. */
public record AuthUser(Long id, String email, String firstName, String lastName, List<String> roles) {

    public static AuthUser from(UserCredentials credentials) {
        return new AuthUser(
                credentials.id(),
                credentials.email(),
                credentials.firstName(),
                credentials.lastName(),
                credentials.roles());
    }
}
