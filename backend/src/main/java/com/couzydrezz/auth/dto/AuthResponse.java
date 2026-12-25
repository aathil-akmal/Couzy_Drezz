package com.couzydrezz.auth.dto;

/**
 * Auth response body (Section 7.2): access token in JSON, refresh token only
 * in the HttpOnly cookie. {@code expiresIn} is the access token lifetime in
 * seconds.
 */
public record AuthResponse(String accessToken, long expiresIn, AuthUser user) {}
