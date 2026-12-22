package com.couzydrezz.support;

import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.List;

/** Builds signed and deliberately malformed tokens for JWT negative tests. */
public final class JwtTestTokens {

    public static final String ALTERNATE_KEY = "alternatealternatealternatealternate";

    private JwtTestTokens() {}

    public static AuthProperties variant(
            AuthProperties base,
            String signingKey,
            String keyId,
            String previousSigningKey,
            String previousKeyId,
            String issuer,
            String audience) {
        return new AuthProperties(
                issuer,
                audience,
                signingKey,
                keyId,
                previousSigningKey,
                previousKeyId,
                base.accessTokenTtl(),
                base.refreshTokenTtl(),
                base.resetTokenTtl(),
                base.userStateCacheTtl(),
                base.cookieSecure(),
                base.bcryptCost(),
                base.loginMaxFailures(),
                base.loginWindow(),
                base.resetEmailLimit(),
                base.resetIpLimit(),
                base.resetWindow(),
                base.webBaseUrl());
    }

    public static String issueWith(
            AuthProperties base,
            String signingKey,
            String keyId,
            String issuer,
            String audience,
            long userId,
            List<String> roles,
            int tokenVersion) {
        return issueWithClock(
                base,
                signingKey,
                keyId,
                issuer,
                audience,
                userId,
                roles,
                tokenVersion,
                Clock.systemUTC());
    }

    public static String issueWithClock(
            AuthProperties base,
            String signingKey,
            String keyId,
            String issuer,
            String audience,
            long userId,
            List<String> roles,
            int tokenVersion,
            Clock clock) {
        AuthProperties properties = variant(base, signingKey, keyId, "", "", issuer, audience);
        return new JwtService(properties, clock).issueAccessToken(userId, roles, tokenVersion).token();
    }

    public static String algNoneHeader(String kid) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(("{\"alg\":\"none\",\"typ\":\"JWT\",\"kid\":\"" + kid + "\"}")
                        .getBytes(StandardCharsets.UTF_8));
    }

    public static String payloadOf(String token) {
        return token.split("\\.")[1];
    }

    public static String tamperPayload(String token, String replacementPayloadBase64Url) {
        String[] parts = token.split("\\.");
        return parts[0] + "." + replacementPayloadBase64Url + "." + parts[2];
    }

    public static String encodeJson(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    public static String decodeBase64Url(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
