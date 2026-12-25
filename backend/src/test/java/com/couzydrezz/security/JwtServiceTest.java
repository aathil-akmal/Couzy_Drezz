package com.couzydrezz.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.support.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class JwtServiceTest {

    private static final String KEY_ONE = "unit-test-signing-key-one-32-bytes-minimum!";
    private static final String KEY_TWO = "unit-test-signing-key-two-32-bytes-minimum!";
    private static final Instant START = Instant.parse("2026-12-22T10:00:00Z");
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final MutableClock clock = new MutableClock(START);

    @Test
    void issued_token_has_plan_header_and_claims() throws Exception {
        JwtService service = service(properties(KEY_ONE, "k1", "", ""), clock);
        JwtService.IssuedAccessToken issued = service.issueAccessToken(42L, List.of("CUSTOMER"), 3);

        String[] parts = issued.token().split("\\.");
        JsonNode header = MAPPER.readTree(Base64.getUrlDecoder().decode(parts[0]));
        JsonNode payload = MAPPER.readTree(Base64.getUrlDecoder().decode(parts[1]));

        assertThat(header.get("alg").asString()).isEqualTo("HS256");
        assertThat(header.get("typ").asString()).isEqualTo("JWT");
        assertThat(header.get("kid").asString()).isEqualTo("k1");

        assertThat(payload.get("iss").asString()).isEqualTo("couzy-drezz-api");
        assertThat(payload.get("aud").asString()).isEqualTo("couzy-drezz-web");
        assertThat(payload.get("sub").asString()).isEqualTo("42");
        assertThat(payload.get("roles").get(0).asString()).isEqualTo("CUSTOMER");
        assertThat(payload.get("jti").asString()).isEqualTo(issued.jti());
        assertThat(payload.get("ver").asInt()).isEqualTo(3);
        assertThat(payload.get("iat").asLong()).isEqualTo(START.getEpochSecond());
        assertThat(payload.get("exp").asLong()).isEqualTo(START.plusSeconds(15 * 60).getEpochSecond());
        assertThat(issued.expiresInSeconds()).isEqualTo(900L);

        JwtService.ParsedAccessToken parsed = service.parse(issued.token());
        assertThat(parsed.userId()).isEqualTo(42L);
        assertThat(parsed.roles()).containsExactly("CUSTOMER");
        assertThat(parsed.tokenVersion()).isEqualTo(3);
        assertThat(parsed.tokenId()).isEqualTo(issued.jti());
        assertThat(parsed.expiresAt()).isEqualTo(START.plusSeconds(900));
    }

    @Test
    void previous_key_still_verifies_after_rotation() {
        JwtService oldService = service(properties(KEY_ONE, "k1", "", ""), clock);
        JwtService rotated = service(properties(KEY_TWO, "k2", KEY_ONE, "k1"), clock);
        JwtService newOnly = service(properties(KEY_TWO, "k2", "", ""), clock);

        JwtService.IssuedAccessToken oldToken = oldService.issueAccessToken(7L, List.of("ADMIN"), 0);
        JwtService.IssuedAccessToken newToken = rotated.issueAccessToken(7L, List.of("ADMIN"), 0);

        assertThat(rotated.parse(oldToken.token()).userId()).isEqualTo(7L);
        assertThat(rotated.parse(newToken.token()).userId()).isEqualTo(7L);
        assertThatThrownBy(() -> newOnly.parse(oldToken.token()))
                .isInstanceOf(JwtService.TokenValidationException.class);
    }

    @Test
    void tampered_payload_is_rejected() throws Exception {
        JwtService service = service(properties(KEY_ONE, "k1", "", ""), clock);
        String token = service.issueAccessToken(1L, List.of("CUSTOMER"), 0).token();
        String[] parts = token.split("\\.");
        JsonNode payload = MAPPER.readTree(Base64.getUrlDecoder().decode(parts[1]));
        String tamperedPayload = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString((payload.toString().replace("CUSTOMER", "ADMIN"))
                        .getBytes(StandardCharsets.UTF_8));
        String tampered = parts[0] + "." + tamperedPayload + "." + parts[2];

        assertThatThrownBy(() -> service.parse(tampered))
                .isInstanceOf(JwtService.TokenValidationException.class)
                .matches(exception -> !((JwtService.TokenValidationException) exception).isExpired());
    }

    @Test
    void token_signed_with_wrong_key_is_rejected() {
        JwtService signer = service(properties(KEY_TWO, "k1", "", ""), clock);
        JwtService verifier = service(properties(KEY_ONE, "k1", "", ""), clock);
        String token = signer.issueAccessToken(1L, List.of("CUSTOMER"), 0).token();

        assertThatThrownBy(() -> verifier.parse(token))
                .isInstanceOf(JwtService.TokenValidationException.class);
    }

    @Test
    void alg_none_is_rejected() {
        JwtService service = service(properties(KEY_ONE, "k1", "", ""), clock);
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\",\"kid\":\"k1\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"1\"}".getBytes(StandardCharsets.UTF_8));
        String token = header + "." + payload + ".";

        assertThatThrownBy(() -> service.parse(token))
                .isInstanceOf(JwtService.TokenValidationException.class);
        assertThatThrownBy(() -> service.parse(header + "." + payload + ".c2ln"))
                .isInstanceOf(JwtService.TokenValidationException.class);
    }

    @Test
    void wrong_issuer_or_audience_is_rejected() {
        JwtService issuer = service(properties(KEY_ONE, "k1", "", ""), clock);
        String token = issuer.issueAccessToken(1L, List.of("CUSTOMER"), 0).token();

        AuthProperties wrongIssuer = new AuthProperties(
                "other-issuer", "couzy-drezz-web", KEY_ONE, "k1", "", "",
                Duration.ofMinutes(15), Duration.ofDays(14), Duration.ofMinutes(30), Duration.ofSeconds(60),
                false, 4, 5, Duration.ofMinutes(15), 3, 10, Duration.ofHours(1), "http://localhost:5173");
        AuthProperties wrongAudience = new AuthProperties(
                "couzy-drezz-api", "other-audience", KEY_ONE, "k1", "", "",
                Duration.ofMinutes(15), Duration.ofDays(14), Duration.ofMinutes(30), Duration.ofSeconds(60),
                false, 4, 5, Duration.ofMinutes(15), 3, 10, Duration.ofHours(1), "http://localhost:5173");

        assertThatThrownBy(() -> service(wrongIssuer, clock).parse(token))
                .isInstanceOf(JwtService.TokenValidationException.class);
        assertThatThrownBy(() -> service(wrongAudience, clock).parse(token))
                .isInstanceOf(JwtService.TokenValidationException.class);
    }

    @Test
    void expired_token_is_rejected_after_sixty_second_skew() {
        JwtService service = service(properties(KEY_ONE, "k1", "", ""), clock);
        String token = service.issueAccessToken(1L, List.of("CUSTOMER"), 0).token();

        clock.advance(Duration.ofMinutes(15).plusSeconds(59));
        assertThat(service.parse(token).userId()).isEqualTo(1L);

        clock.advance(Duration.ofSeconds(2));
        assertThatThrownBy(() -> service.parse(token))
                .isInstanceOfSatisfying(JwtService.TokenValidationException.class, exception -> {
                    assertThat(exception.isExpired()).isTrue();
                });
    }

    @Test
    void missing_or_short_signing_key_fails_startup() {
        assertThatThrownBy(() -> service(properties("", "k1", "", ""), clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SIGNING_KEY");
        assertThatThrownBy(() -> service(properties("too-short", "k1", "", ""), clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
        assertThatThrownBy(() -> service(properties(KEY_ONE, "k1", "short", "k0"), clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_PREVIOUS_SIGNING_KEY");
        assertThatThrownBy(() -> service(properties(KEY_ONE, "k1", KEY_TWO, "k1"), clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("previous-key-id");
    }

    @Test
    void malformed_tokens_are_rejected() {
        JwtService service = service(properties(KEY_ONE, "k1", "", ""), clock);
        String valid = service.issueAccessToken(1L, List.of("CUSTOMER"), 0).token();
        String[] parts = valid.split("\\.");
        List<String> malformed = List.of(
                "",
                "abc",
                parts[0] + "." + parts[1],
                parts[0] + "." + parts[1] + ".",
                valid + ".extra",
                parts[0] + "." + parts[1] + ".@@@",
                parts[0] + "." + parts[1] + ".ab+cd/ef",
                "@@@." + parts[1] + "." + parts[2],
                parts[0] + ".@@@." + parts[2],
                "....");
        for (String bad : malformed) {
            assertThatThrownBy(() -> service.parse(bad))
                    .isInstanceOf(JwtService.TokenValidationException.class);
        }
        assertThatThrownBy(() -> service.parse(null))
                .isInstanceOf(JwtService.TokenValidationException.class);
    }

    static AuthProperties properties(String key, String keyId, String previousKey, String previousKeyId) {
        return new AuthProperties(
                "couzy-drezz-api",
                "couzy-drezz-web",
                key,
                keyId,
                previousKey,
                previousKeyId,
                Duration.ofMinutes(15),
                Duration.ofDays(14),
                Duration.ofMinutes(30),
                Duration.ofSeconds(60),
                false,
                4,
                5,
                Duration.ofMinutes(15),
                3,
                10,
                Duration.ofHours(1),
                "http://localhost:5173");
    }

    private static JwtService service(AuthProperties properties, MutableClock clock) {
        return new JwtService(properties, clock);
    }

    @SuppressWarnings("unused")
    private static Map<String, Object> unused() {
        return Map.of();
    }
}
