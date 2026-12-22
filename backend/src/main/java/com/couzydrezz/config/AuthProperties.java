package com.couzydrezz.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Authentication and token settings (Architecture Plan v1.2, Sections 8.1,
 * 8.2, 8.5 and 8.8). Values come from profile YAML, which reads environment
 * variables; no credential is committed here.
 *
 * @param issuer             {@code iss} claim expected and issued
 * @param audience           {@code aud} claim expected and issued
 * @param signingKey         active HS256 signing key (at least 32 bytes)
 * @param keyId              active {@code kid} header value
 * @param previousSigningKey optional previous signing key kept for verification during rotation
 * @param previousKeyId      {@code kid} of the previous signing key
 * @param accessTokenTtl     access token lifetime (default 15 minutes)
 * @param refreshTokenTtl    refresh token and cookie lifetime (default 14 days)
 * @param resetTokenTtl      password-reset token lifetime (default 30 minutes)
 * @param userStateCacheTtl  cached user-state lookup lifetime (default 60 seconds)
 * @param cookieSecure       whether the refresh cookie carries the {@code Secure} attribute
 * @param bcryptCost         BCrypt hashing cost (default 12)
 * @param loginMaxFailures   failed logins per (IP, email) within {@code loginWindow}
 * @param loginWindow        login failure window (default 15 minutes)
 * @param resetEmailLimit    forgot-password requests per email within {@code resetWindow}
 * @param resetIpLimit       forgot-password requests per IP within {@code resetWindow}
 * @param resetWindow        forgot-password fixed window (default 1 hour)
 * @param webBaseUrl         public SPA origin used to build password-reset links
 */
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(
        String issuer,
        String audience,
        String signingKey,
        String keyId,
        String previousSigningKey,
        String previousKeyId,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        Duration resetTokenTtl,
        Duration userStateCacheTtl,
        boolean cookieSecure,
        int bcryptCost,
        int loginMaxFailures,
        Duration loginWindow,
        int resetEmailLimit,
        int resetIpLimit,
        Duration resetWindow,
        String webBaseUrl) {}
