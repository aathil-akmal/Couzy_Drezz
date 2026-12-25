package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.VALID_PASSWORD;
import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.cookieValue;
import static com.couzydrezz.support.TestSupport.jsonPost;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.refreshCookieHeader;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static com.couzydrezz.support.TestSupport.trusted;
import static com.couzydrezz.support.TestSupport.withRefreshCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.auth.service.TokenGenerator;
import com.couzydrezz.support.TestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class RefreshTokenReuseIntegrationTest extends AbstractMySqlIntegrationTest {

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void replayed_refresh_token_revokes_every_family_bumps_version_audits_and_logs(CapturedOutput output)
            throws Exception {
        TestSupport.CustomerSession familyOne = registerCustomer(mockMvc, "reuse");
        TestSupport.CustomerSession familyTwo =
                TestSupport.login(mockMvc, familyOne.email(), VALID_PASSWORD);
        TestSupport.CustomerSession familyThree =
                TestSupport.login(mockMvc, familyOne.email(), VALID_PASSWORD);
        long userId = familyOne.userId();

        MvcResult firstRotation = mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/refresh"), familyOne.refreshToken())))
                .andExpect(status().isOk())
                .andReturn();
        String rotatedToken = cookieValue(refreshCookieHeader(firstRotation));
        String rotatedAccessToken = parse(firstRotation).get("accessToken").asString();
        assertThat(rotatedToken).isNotBlank().isNotEqualTo(familyOne.refreshToken());

        MvcResult replay = mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/refresh"), familyOne.refreshToken())))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
                .andReturn();
        assertThat(refreshCookieHeader(replay)).contains("Max-Age=0");

        Integer activeFamilies = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ? AND revoked_at IS NULL",
                Integer.class,
                userId);
        assertThat(activeFamilies).isZero();

        Integer tokenVersion = jdbcTemplate.queryForObject(
                "SELECT token_version FROM users WHERE id = ?", Integer.class, userId);
        assertThat(tokenVersion).isEqualTo(1);

        Integer reuseAudits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_log WHERE actor_user_id = ? AND action = 'REFRESH_REUSED'",
                Integer.class,
                userId);
        assertThat(reuseAudits).isEqualTo(1);
        String detail = jdbcTemplate.queryForObject(
                "SELECT CAST(detail AS CHAR) FROM security_audit_log WHERE actor_user_id = ? "
                        + "AND action = 'REFRESH_REUSED' LIMIT 1",
                String.class,
                userId);
        assertThat(detail).contains("familyId");

        // The rotated access token dies immediately because the cached user state was evicted on bump.
        mockMvc.perform(bearer(get("/api/v1/account/profile"), rotatedAccessToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        // Other devices' refresh cookies are dead too.
        mockMvc.perform(trusted(withRefreshCookie(post("/api/v1/auth/refresh"), familyTwo.refreshToken())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        mockMvc.perform(trusted(withRefreshCookie(post("/api/v1/auth/refresh"), familyThree.refreshToken())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        // Re-authentication with the correct password still works.
        TestSupport.CustomerSession fresh = TestSupport.login(mockMvc, familyOne.email(), VALID_PASSWORD);
        mockMvc.perform(bearer(get("/api/v1/account/profile"), fresh.accessToken()))
                .andExpect(status().isOk());

        assertThat(output.getOut())
                .contains("REFRESH_REUSE_DETECTED")
                .doesNotContain(familyOne.refreshToken())
                .doesNotContain(rotatedToken)
                .doesNotContain(familyTwo.refreshToken())
                .doesNotContain(rotatedAccessToken);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void rotation_keeps_hash_only_storage_and_never_logs_tokens(CapturedOutput output) throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "rotate");
        MvcResult rotated = mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/refresh"), customer.refreshToken())))
                .andExpect(status().isOk())
                .andReturn();
        String newToken = cookieValue(refreshCookieHeader(rotated));
        String newAccessToken = parse(rotated).get("accessToken").asString();

        assertThat(output.getOut())
                .doesNotContain(customer.refreshToken())
                .doesNotContain(newToken)
                .doesNotContain(newAccessToken)
                .doesNotContain(VALID_PASSWORD);

        MvcResult second = mockMvc.perform(trusted(withRefreshCookie(post("/api/v1/auth/refresh"), newToken)))
                .andExpect(status().isOk())
                .andReturn();
        String thirdToken = cookieValue(refreshCookieHeader(second));
        Integer familyRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ?", Integer.class, customer.userId());
        assertThat(familyRows).isEqualTo(3);
        Integer distinctHashes = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT token_hash) FROM refresh_tokens WHERE user_id = ?",
                Integer.class,
                customer.userId());
        assertThat(distinctHashes).isEqualTo(3);
        Integer tokensStoredRaw = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE token_hash IN (?, ?, ?)",
                Integer.class,
                customer.refreshToken(),
                newToken,
                thirdToken);
        assertThat(tokensStoredRaw).isZero();
    }

    @Test
    void expired_unknown_version_mismatched_and_disabled_sessions_fail_without_reuse_audit() throws Exception {
        // Expired token.
        TestSupport.CustomerSession expired = registerCustomer(mockMvc, "expired");
        jdbcTemplate.update(
                "UPDATE refresh_tokens SET expires_at = DATE_SUB(expires_at, INTERVAL 15 DAY) WHERE token_hash = ?",
                TokenGenerator.sha256Hex(expired.refreshToken()));
        MvcResult expiredResult = mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/refresh"), expired.refreshToken())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
                .andReturn();
        assertThat(refreshCookieHeader(expiredResult)).contains("Max-Age=0");
        assertNoReuseAudit(expired.userId());
        assertThat(tokenVersion(expired.userId())).isZero();

        // Unknown raw token.
        MvcResult unknown = mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/refresh"), "not-a-real-refresh-token")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
                .andReturn();
        assertThat(refreshCookieHeader(unknown)).contains("Max-Age=0");

        // Token version stored on the token no longer matches the user's current version.
        TestSupport.CustomerSession versionMismatch = registerCustomer(mockMvc, "version");
        jdbcTemplate.update("UPDATE users SET token_version = 5 WHERE id = ?", versionMismatch.userId());
        mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/refresh"), versionMismatch.refreshToken())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        assertNoReuseAudit(versionMismatch.userId());
        assertThat(tokenVersion(versionMismatch.userId())).isEqualTo(5);

        // Disabled account: refresh fails immediately.
        TestSupport.CustomerSession disabled = registerCustomer(mockMvc, "disabled-refresh");
        jdbcTemplate.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", disabled.userId());
        mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/refresh"), disabled.refreshToken())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        assertNoReuseAudit(disabled.userId());

        // Unknown login after disable is still blocked.
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", disabled.email(), "password", VALID_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    private void assertNoReuseAudit(long userId) {
        Integer audits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_log WHERE actor_user_id = ? AND action = 'REFRESH_REUSED'",
                Integer.class,
                userId);
        assertThat(audits).isZero();
    }

    private int tokenVersion(long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT token_version FROM users WHERE id = ?", Integer.class, userId);
    }
}
