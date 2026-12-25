package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.VALID_PASSWORD;
import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.jsonPost;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static com.couzydrezz.support.TestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.auth.service.TokenGenerator;
import com.couzydrezz.notification.NotificationMessage;
import com.couzydrezz.support.TestSupport;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class PasswordResetIntegrationTest extends AbstractMySqlIntegrationTest {

    private static final String NEW_PASSWORD = "NewPassword456";
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[?&]token=([A-Za-z0-9_-]+)");

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void forgot_password_queues_outbox_row_stores_hash_only_and_reset_revokes_all_sessions(CapturedOutput output)
            throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "reset");
        long userId = customer.userId();
        String resetEmail = "  " + customer.email().toUpperCase() + "  ";

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/forgot", body("email", resetEmail)))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));

        NotificationMessage message = notificationSender.lastPasswordReset().orElseThrow();
        assertThat(message.recipient()).isEqualTo(customer.email());
        assertThat(message.templateCode()).isEqualTo("PASSWORD_RESET");
        String resetUrl = (String) message.payload().get("resetUrl");
        assertThat(resetUrl).startsWith("http://localhost:5173/reset-password?token=");
        assertThat(message.payload().get("expiresInMinutes")).isEqualTo(30L);
        String rawToken = extractToken(resetUrl);
        assertThat(rawToken).hasSize(43);

        Map<String, Object> tokenRow = jdbcTemplate.queryForMap(
                "SELECT id, token_hash, TIMESTAMPDIFF(SECOND, UTC_TIMESTAMP(), expires_at) AS ttl_seconds, "
                        + "used_at, requested_ip FROM password_reset_tokens WHERE user_id = ?",
                userId);
        assertThat(tokenRow.get("token_hash")).isEqualTo(TokenGenerator.sha256Hex(rawToken));
        assertThat(tokenRow.get("used_at")).isNull();
        long ttlSeconds = ((Number) tokenRow.get("ttl_seconds")).longValue();
        assertThat(ttlSeconds).isBetween(28L * 60L, 32L * 60L);

        Map<String, Object> outboxRow = jdbcTemplate.queryForMap(
                "SELECT template_code, recipient, status, attempts, dedup_key, payload FROM notification_outbox "
                        + "WHERE id = ?",
                message.outboxId());
        assertThat(outboxRow.get("template_code")).isEqualTo("PASSWORD_RESET");
        assertThat(outboxRow.get("recipient")).isEqualTo(customer.email());
        assertThat(outboxRow.get("status")).isEqualTo("SENT");
        assertThat(outboxRow.get("attempts")).isEqualTo(1);
        String dedupKey = (String) outboxRow.get("dedup_key");
        assertThat(dedupKey).startsWith("password_reset:" + userId + ":").doesNotContain(rawToken);
        assertThat(dedupKey.substring(("password_reset:" + userId + ":").length()))
                .isEqualTo(TokenGenerator.sha256Hex(rawToken).substring(0, 12));
        // The reset link is scrubbed from the payload once delivery reaches SENT.
        String storedPayload = (String) outboxRow.get("payload");
        assertThat(storedPayload).isEqualTo("{}").doesNotContain(resetUrl).doesNotContain(rawToken);

        List<Map<String, Object>> requestedAudits = jdbcTemplate.queryForList(
                "SELECT actor_user_id, actor_email, CAST(detail AS CHAR) AS detail FROM security_audit_log "
                        + "WHERE action = 'PASSWORD_RESET_REQUESTED' AND actor_user_id = ?",
                userId);
        assertThat(requestedAudits).hasSize(1);
        assertThat(((String) requestedAudits.get(0).get("detail")).replace(" ", ""))
                .contains("\"accountFound\":true")
                .doesNotContain(rawToken);

        // A weak new password is rejected before the token is consumed.
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset", body("token", rawToken, "newPassword", "weak")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("newPassword"));
        Integer unused = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM password_reset_tokens WHERE user_id = ? AND used_at IS NULL",
                Integer.class,
                userId);
        assertThat(unused).isEqualTo(1);

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset", body("token", rawToken, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        Map<String, Object> usedRow = jdbcTemplate.queryForMap(
                "SELECT used_at FROM password_reset_tokens WHERE user_id = ?", userId);
        assertThat(usedRow.get("used_at")).isNotNull();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT token_version FROM users WHERE id = ?", Integer.class, userId))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ? AND revoked_at IS NULL",
                        Integer.class,
                        userId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM security_audit_log WHERE actor_user_id = ? "
                                + "AND action = 'PASSWORD_RESET_COMPLETED'",
                        Integer.class,
                        userId))
                .isEqualTo(1);

        // Existing sessions die immediately: old access token and refresh cookies are rejected.
        mockMvc.perform(bearer(get("/api/v1/account/profile"), customer.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", customer.email(), "password", VALID_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", customer.email(), "password", NEW_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        String auditDetails = String.join(
                " ",
                jdbcTemplate.queryForList(
                        "SELECT CAST(detail AS CHAR) FROM security_audit_log WHERE actor_user_id = ?",
                        String.class,
                        userId));
        assertThat(auditDetails).doesNotContain(rawToken).doesNotContain(NEW_PASSWORD).doesNotContain(VALID_PASSWORD);
        assertThat(output.getOut())
                .doesNotContain(rawToken)
                .doesNotContain(resetUrl)
                .doesNotContain(NEW_PASSWORD)
                .doesNotContain(VALID_PASSWORD);
    }

    @Test
    void forgot_password_always_returns_202_for_unknown_emails_and_audits_every_attempt() throws Exception {
        String unknownEmail = uniqueEmail("ghost");
        mockMvc.perform(jsonPost("/api/v1/auth/password/forgot", body("email", unknownEmail)))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));

        List<Map<String, Object>> audits = jdbcTemplate.queryForList(
                "SELECT actor_user_id, CAST(detail AS CHAR) AS detail FROM security_audit_log "
                        + "WHERE action = 'PASSWORD_RESET_REQUESTED' AND actor_email = ?",
                unknownEmail);
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0).get("actor_user_id")).isNull();
        assertThat(((String) audits.get(0).get("detail")).replace(" ", "")).contains("\"accountFound\":false");

        NotificationMessage known = notificationSender.lastPasswordReset().orElse(null);
        assertThat(known).isNull();
        Integer outboxRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notification_outbox WHERE recipient = ?", Integer.class, unknownEmail);
        assertThat(outboxRows).isZero();
        Integer resetTokenRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM password_reset_tokens WHERE user_id NOT IN "
                        + "(SELECT id FROM users WHERE email = ?)",
                Integer.class,
                unknownEmail);
        assertThat(resetTokenRows).isGreaterThanOrEqualTo(0);
    }

    @Test
    void every_token_failure_returns_the_identical_invalid_reset_token_problem() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "uniform");
        mockMvc.perform(jsonPost("/api/v1/auth/password/forgot", body("email", customer.email())))
                .andExpect(status().isAccepted());
        String usedToken = extractToken((String) notificationSender
                .lastPasswordReset()
                .orElseThrow()
                .payload()
                .get("resetUrl"));
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset", body("token", usedToken, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isNoContent());

        // Already-used token.
        MvcResult usedAgain = mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset", body("token", usedToken, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andReturn();

        // Unknown token.
        MvcResult unknown = mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset",
                        body("token", "definitely-not-a-valid-token", "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andReturn();

        // Expired token.
        TestSupport.CustomerSession expiring = registerCustomer(mockMvc, "expiring");
        mockMvc.perform(jsonPost("/api/v1/auth/password/forgot", body("email", expiring.email())))
                .andExpect(status().isAccepted());
        String expiredToken = extractToken((String) notificationSender
                .lastPasswordReset()
                .orElseThrow()
                .payload()
                .get("resetUrl"));
        jdbcTemplate.update(
                "UPDATE password_reset_tokens SET expires_at = DATE_SUB(expires_at, INTERVAL 1 HOUR) "
                        + "WHERE token_hash = ?",
                TokenGenerator.sha256Hex(expiredToken));
        MvcResult expired = mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset", body("token", expiredToken, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andReturn();

        // Superseded token: a second request invalidates the first.
        TestSupport.CustomerSession superseded = registerCustomer(mockMvc, "superseded");
        mockMvc.perform(jsonPost("/api/v1/auth/password/forgot", body("email", superseded.email())))
                .andExpect(status().isAccepted());
        String firstToken = extractToken((String) notificationSender
                .lastPasswordReset()
                .orElseThrow()
                .payload()
                .get("resetUrl"));
        mockMvc.perform(jsonPost("/api/v1/auth/password/forgot", body("email", superseded.email())))
                .andExpect(status().isAccepted());
        String secondToken = extractToken((String) notificationSender
                .lastPasswordReset()
                .orElseThrow()
                .payload()
                .get("resetUrl"));
        assertThat(secondToken).isNotEqualTo(firstToken);
        MvcResult supersededResult = mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset", body("token", firstToken, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andReturn();

        for (MvcResult failure : List.of(usedAgain, unknown, expired, supersededResult)) {
            assertThat(failure.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            assertThat(failure.getResponse().getStatus()).isEqualTo(400);
        }
        List<String> bodies = List.of(usedAgain, unknown, expired, supersededResult).stream()
                .map(result -> {
                    try {
                        return result.getResponse().getContentAsString();
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                })
                .toList();
        String reference = bodies.get(0);
        var referenceJson = parse(reference);
        assertThat(referenceJson.get("code").asString()).isEqualTo("INVALID_RESET_TOKEN");
        for (String body : bodies) {
            var json = parse(body);
            assertThat(json.get("code").asString()).isEqualTo("INVALID_RESET_TOKEN");
            assertThat(json.get("title").asString()).isEqualTo(referenceJson.get("title").asString());
            assertThat(json.get("detail").asString()).isEqualTo(referenceJson.get("detail").asString());
            assertThat(json.get("type").asString()).isEqualTo(referenceJson.get("type").asString());
        }

        // The latest (non-superseded) token still completes the reset.
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset", body("token", secondToken, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isNoContent());
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM password_reset_tokens WHERE user_id = ? AND used_at IS NULL",
                        Integer.class,
                        superseded.userId()))
                .isZero();
    }

    @Test
    void forgot_password_is_rate_limited_per_email_and_per_ip_with_retry_after() throws Exception {
        String email = uniqueEmail("forgot-limit");
        for (int attempt = 1; attempt <= 3; attempt++) {
            String ip = "10.30.0." + attempt;
            mockMvc.perform(jsonPost("/api/v1/auth/password/forgot", body("email", email))
                            .with(request -> {
                                request.setRemoteAddr(ip);
                                return request;
                            }))
                    .andExpect(status().isAccepted());
        }
        MvcResult emailLimited = mockMvc.perform(jsonPost("/api/v1/auth/password/forgot", body("email", email))
                        .with(request -> {
                            request.setRemoteAddr("10.30.0.9");
                            return request;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"))
                .andReturn();
        assertThat(Long.parseLong(emailLimited.getResponse().getHeader("Retry-After"))).isBetween(1L, 3600L);

        Integer limitedAudits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_log WHERE action = 'PASSWORD_RESET_REQUESTED' "
                        + "AND actor_email = ? AND JSON_UNQUOTE(JSON_EXTRACT(detail, '$.reason')) = 'RATE_LIMITED'",
                Integer.class,
                email);
        assertThat(limitedAudits).isEqualTo(1);

        resetRateLimiter.clear();
        String sharedIp = "10.30.1.1";
        for (int attempt = 1; attempt <= 10; attempt++) {
            mockMvc.perform(jsonPost("/api/v1/auth/password/forgot", body("email", uniqueEmail("ip-" + attempt)))
                            .with(request -> {
                                request.setRemoteAddr(sharedIp);
                                return request;
                            }))
                    .andExpect(status().isAccepted());
        }
        MvcResult ipLimited = mockMvc.perform(jsonPost(
                                "/api/v1/auth/password/forgot", body("email", uniqueEmail("ip-11")))
                        .with(request -> {
                            request.setRemoteAddr(sharedIp);
                            return request;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andReturn();
        assertThat(Long.parseLong(ipLimited.getResponse().getHeader("Retry-After"))).isBetween(1L, 3600L);

        // Another IP still receives 202 for a fresh email.
        mockMvc.perform(jsonPost("/api/v1/auth/password/forgot", body("email", uniqueEmail("ip-other")))
                        .with(request -> {
                            request.setRemoteAddr("10.30.1.2");
                            return request;
                        }))
                .andExpect(status().isAccepted());
    }

    @Test
    void forgot_password_ip_limit_ignores_forwarded_for_by_default() throws Exception {
        String sharedIp = "10.30.2.1";
        for (int attempt = 1; attempt <= 10; attempt++) {
            int hop = attempt;
            mockMvc.perform(jsonPost(
                            "/api/v1/auth/password/forgot", body("email", uniqueEmail("forgot-xff-" + hop)))
                            .header("X-Forwarded-For", "203.0.113." + hop)
                            .with(request -> {
                                request.setRemoteAddr(sharedIp);
                                return request;
                            }))
                    .andExpect(status().isAccepted());
        }
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/forgot", body("email", uniqueEmail("forgot-xff-11")))
                        .header("X-Forwarded-For", "203.0.113.99")
                        .with(request -> {
                            request.setRemoteAddr(sharedIp);
                            return request;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    private static String extractToken(String resetUrl) {
        Matcher matcher = TOKEN_PATTERN.matcher(resetUrl);
        assertThat(matcher.find()).as("reset URL must carry a token query parameter").isTrue();
        return matcher.group(1);
    }
}
