package com.couzydrezz.security;

import com.couzydrezz.config.AuthProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HS256 access-token issuer and verifier (Section 8.1). The algorithm is
 * pinned, the {@code kid} header selects a key from the key ring, and the
 * previous key stays available for verification during rotation. Startup fails
 * if the active key is missing or shorter than 256 bits (32 bytes).
 */
@Component
public class JwtService {

    public static final String ALGORITHM = "HS256";
    private static final int MIN_KEY_BYTES = 32;
    private static final long CLOCK_SKEW_SECONDS = 60;
    private static final int MAX_TOKEN_LENGTH = 8192;
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final String issuer;
    private final String audience;
    private final String activeKeyId;
    private final byte[] activeKey;
    private final Map<String, byte[]> verificationKeys;
    private final Duration accessTokenTtl;
    private final Clock clock;

    public JwtService(AuthProperties properties, Clock clock) {
        this.issuer = requireText(properties.issuer(), "app.auth.issuer / JWT_ISSUER");
        this.audience = requireText(properties.audience(), "app.auth.audience / JWT_AUDIENCE");
        this.activeKeyId = requireText(properties.keyId(), "app.auth.key-id / JWT_KEY_ID");
        this.activeKey = requireKey(properties.signingKey(), "app.auth.signing-key / JWT_SIGNING_KEY");
        this.clock = clock;
        this.accessTokenTtl = properties.accessTokenTtl() == null
                ? Duration.ofMinutes(15)
                : properties.accessTokenTtl();
        if (accessTokenTtl.isZero() || accessTokenTtl.isNegative()) {
            throw new IllegalStateException("app.auth.access-token-ttl / ACCESS_TOKEN_TTL must be positive.");
        }

        Map<String, byte[]> keys = new LinkedHashMap<>();
        keys.put(activeKeyId, activeKey);
        if (properties.previousSigningKey() != null && !properties.previousSigningKey().isBlank()) {
            String previousKeyId = requireText(
                    properties.previousKeyId(), "app.auth.previous-key-id / JWT_PREVIOUS_KEY_ID");
            if (previousKeyId.equals(activeKeyId)) {
                throw new IllegalStateException(
                        "app.auth.previous-key-id must differ from the active app.auth.key-id.");
            }
            keys.put(
                    previousKeyId,
                    requireKey(
                            properties.previousSigningKey(),
                            "app.auth.previous-signing-key / JWT_PREVIOUS_SIGNING_KEY"));
        }
        this.verificationKeys = Map.copyOf(keys);
    }

    public IssuedAccessToken issueAccessToken(long userId, List<String> roles, int tokenVersion) {
        Instant issuedAt = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        Instant expiresAt = issuedAt.plus(accessTokenTtl);
        String jti = UUID.randomUUID().toString();

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", ALGORITHM);
        header.put("typ", "JWT");
        header.put("kid", activeKeyId);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("iss", issuer);
        payload.put("aud", audience);
        payload.put("sub", Long.toString(userId));
        payload.put("roles", roles == null ? List.of() : List.copyOf(roles));
        payload.put("jti", jti);
        payload.put("iat", issuedAt.getEpochSecond());
        payload.put("exp", expiresAt.getEpochSecond());
        payload.put("ver", tokenVersion);

        String signingInput = encodeJson(header) + "." + encodeJson(payload);
        String signature = base64Url(hmac(activeKey, signingInput));
        return new IssuedAccessToken(
                signingInput + "." + signature,
                jti,
                issuedAt,
                expiresAt,
                accessTokenTtl.toSeconds());
    }

    /**
     * Verifies and parses an access token.
     *
     * @throws TokenValidationException with {@code expired=true} for an expired token, otherwise invalid
     */
    public ParsedAccessToken parse(String token) {
        if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH) {
            throw TokenValidationException.invalid();
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
            throw TokenValidationException.invalid();
        }

        JsonNode header;
        try {
            header = jsonMapper.readTree(decodeBase64Url(parts[0]));
        } catch (RuntimeException exception) {
            throw TokenValidationException.invalid();
        }
        if (header == null || !header.isObject()) {
            throw TokenValidationException.invalid();
        }
        JsonNode typ = header.get("typ");
        if (typ != null && (!typ.isString() || !"JWT".equals(typ.asString()))) {
            throw TokenValidationException.invalid();
        }
        JsonNode alg = header.get("alg");
        if (alg == null || !alg.isString() || !ALGORITHM.equals(alg.asString())) {
            throw TokenValidationException.invalid();
        }
        JsonNode kid = header.get("kid");
        if (kid == null || !kid.isString()) {
            throw TokenValidationException.invalid();
        }
        byte[] verificationKey = verificationKeys.get(kid.asString());
        if (verificationKey == null) {
            throw TokenValidationException.invalid();
        }

        byte[] providedSignature;
        try {
            providedSignature = decodeBase64Url(parts[2]);
        } catch (RuntimeException exception) {
            throw TokenValidationException.invalid();
        }
        String signingInput = parts[0] + "." + parts[1];
        byte[] expectedSignature = hmac(verificationKey, signingInput);
        if (!MessageDigest.isEqual(expectedSignature, providedSignature)) {
            throw TokenValidationException.invalid();
        }

        JsonNode payload;
        try {
            payload = jsonMapper.readTree(decodeBase64Url(parts[1]));
        } catch (RuntimeException exception) {
            throw TokenValidationException.invalid();
        }
        if (payload == null || !payload.isObject()) {
            throw TokenValidationException.invalid();
        }

        JsonNode iss = payload.get("iss");
        if (iss == null || !iss.isString() || !issuer.equals(iss.asString())) {
            throw TokenValidationException.invalid();
        }
        if (!audienceMatches(payload.get("aud"))) {
            throw TokenValidationException.invalid();
        }

        Long expEpoch = integralLong(payload.get("exp"));
        Long iatEpoch = integralLong(payload.get("iat"));
        Integer version = integralInt(payload.get("ver"));
        JsonNode subNode = payload.get("sub");
        JsonNode jtiNode = payload.get("jti");
        JsonNode rolesNode = payload.get("roles");
        if (expEpoch == null
                || iatEpoch == null
                || version == null
                || version < 0
                || subNode == null
                || !subNode.isString()
                || subNode.asString().isBlank()
                || jtiNode == null
                || !jtiNode.isString()
                || jtiNode.asString().isBlank()
                || rolesNode == null
                || !rolesNode.isArray()) {
            throw TokenValidationException.invalid();
        }

        long userId;
        try {
            userId = Long.parseLong(subNode.asString());
        } catch (NumberFormatException exception) {
            throw TokenValidationException.invalid();
        }
        if (userId <= 0) {
            throw TokenValidationException.invalid();
        }

        List<String> roles = new ArrayList<>();
        for (JsonNode roleNode : rolesNode) {
            if (!roleNode.isString() || roleNode.asString().isBlank()) {
                throw TokenValidationException.invalid();
            }
            roles.add(roleNode.asString());
        }

        Instant issuedAt = Instant.ofEpochSecond(iatEpoch);
        Instant expiresAt = Instant.ofEpochSecond(expEpoch);
        Instant now = clock.instant();
        if (now.isAfter(expiresAt.plusSeconds(CLOCK_SKEW_SECONDS))) {
            throw TokenValidationException.expired();
        }
        if (issuedAt.isAfter(now.plusSeconds(CLOCK_SKEW_SECONDS))) {
            throw TokenValidationException.invalid();
        }

        return new ParsedAccessToken(
                userId, List.copyOf(roles), jtiNode.asString(), issuedAt, expiresAt, version);
    }

    public String activeKeyId() {
        return activeKeyId;
    }

    public long accessTokenTtlSeconds() {
        return accessTokenTtl.toSeconds();
    }

    private boolean audienceMatches(JsonNode aud) {
        if (aud == null) {
            return false;
        }
        if (aud.isString()) {
            return audience.equals(aud.asString());
        }
        if (aud.isArray()) {
            for (JsonNode item : aud) {
                if (item.isString() && audience.equals(item.asString())) {
                    return true;
                }
            }
        }
        return false;
    }

    private String encodeJson(Map<String, Object> value) {
        return base64Url(jsonMapper.writeValueAsString(value).getBytes(StandardCharsets.UTF_8));
    }

    private static Long integralLong(JsonNode node) {
        if (node == null || !node.isIntegralNumber()) {
            return null;
        }
        return node.asLong();
    }

    private static Integer integralInt(JsonNode node) {
        if (node == null || !node.isIntegralNumber()) {
            return null;
        }
        long value = node.asLong();
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            return null;
        }
        return (int) value;
    }

    private static String requireText(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(propertyName + " is required and must not be blank.");
        }
        return value.trim();
    }

    private static byte[] requireKey(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    propertyName + " is required (HS256 signing key, at least 32 bytes).");
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException(
                    propertyName + " must be at least " + MIN_KEY_BYTES + " bytes for HS256.");
        }
        return bytes;
    }

    private static byte[] hmac(byte[] key, String signingInput) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception exception) {
            throw new IllegalStateException("HS256 signing is unavailable.", exception);
        }
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] decodeBase64Url(String value) {
        return Base64.getUrlDecoder().decode(value);
    }

    /** Successfully issued access token and its metadata. */
    public record IssuedAccessToken(
            String token, String jti, Instant issuedAt, Instant expiresAt, long expiresInSeconds) {}

    /** Verified access token claims. */
    public record ParsedAccessToken(
            long userId,
            List<String> roles,
            String tokenId,
            Instant issuedAt,
            Instant expiresAt,
            int tokenVersion) {}

    /** Raised for any invalid or expired access token. */
    public static class TokenValidationException extends RuntimeException {

        private final boolean expired;

        private TokenValidationException(boolean expired) {
            super(expired ? "Access token expired." : "Access token invalid.", null, false, false);
            this.expired = expired;
        }

        public static TokenValidationException invalid() {
            return new TokenValidationException(false);
        }

        public static TokenValidationException expired() {
            return new TokenValidationException(true);
        }

        public boolean isExpired() {
            return expired;
        }
    }
}
