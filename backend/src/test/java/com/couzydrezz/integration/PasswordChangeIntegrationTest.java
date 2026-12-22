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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.auth.service.TokenGenerator;
import com.couzydrezz.support.TestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class PasswordChangeIntegrationTest extends AbstractMySqlIntegrationTest {

    private static final String NEW_PASSWORD = "ChangedPass789";

    @Test
    void change_password_bumps_version_revokes_other_families_and_returns_a_fresh_session() throws Exception {
        TestSupport.CustomerSession currentDevice = registerCustomer(mockMvc, "change");
        TestSupport.CustomerSession otherDevice =
                TestSupport.login(mockMvc, currentDevice.email(), VALID_PASSWORD);
        long userId = currentDevice.userId();

        // Warm the cached user state so the test proves eviction on password change.
        mockMvc.perform(bearer(get("/api/v1/account/profile"), currentDevice.accessToken()))
                .andExpect(status().isOk());

        MvcResult changed = mockMvc.perform(bearer(
                        put("/api/v1/account/profile/password")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(TestSupport.json(body(
                                        "currentPassword", VALID_PASSWORD, "newPassword", NEW_PASSWORD))),
                        currentDevice.accessToken()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.id").value(userId))
                .andExpect(jsonPath("$.user.roles[0]").value("CUSTOMER"))
                .andReturn();

        String newAccessToken = parse(changed).get("accessToken").asString();
        String setCookie = refreshCookieHeader(changed);
        assertThat(setCookie)
                .contains("Path=/api/v1/auth")
                .contains("HttpOnly")
                .contains("SameSite=Lax")
                .contains("Max-Age=1209600");
        String newRefreshToken = cookieValue(setCookie);
        assertThat(newRefreshToken)
                .isNotBlank()
                .isNotEqualTo(currentDevice.refreshToken())
                .isNotEqualTo(otherDevice.refreshToken());
        assertThat(changed.getResponse().getContentAsString()).doesNotContain(newRefreshToken);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT token_version FROM users WHERE id = ?", Integer.class, userId))
                .isEqualTo(1);
        Integer activeTokens = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ? AND revoked_at IS NULL",
                Integer.class,
                userId);
        assertThat(activeTokens).isEqualTo(1);
        Integer oldTokensActive = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE token_hash IN (?, ?) AND revoked_at IS NULL",
                Integer.class,
                TokenGenerator.sha256Hex(currentDevice.refreshToken()),
                TokenGenerator.sha256Hex(otherDevice.refreshToken()));
        assertThat(oldTokensActive).isZero();
        var newTokenRow = jdbcTemplate.queryForMap(
                "SELECT family_id, token_version FROM refresh_tokens WHERE token_hash = ?",
                TokenGenerator.sha256Hex(newRefreshToken));
        assertThat(newTokenRow.get("token_version")).isEqualTo(1);
        Integer oldFamilyRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ? AND family_id = ?",
                Integer.class,
                userId,
                newTokenRow.get("family_id"));
        assertThat(oldFamilyRows).isEqualTo(1);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM security_audit_log WHERE actor_user_id = ? AND action = 'PASSWORD_CHANGED'",
                        Integer.class,
                        userId))
                .isEqualTo(1);

        // Both old access tokens are rejected immediately because the cache entry was evicted.
        mockMvc.perform(bearer(get("/api/v1/account/profile"), currentDevice.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        mockMvc.perform(bearer(get("/api/v1/account/profile"), otherDevice.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        // The returned session works on the current device.
        mockMvc.perform(bearer(get("/api/v1/account/profile"), newAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId));
        MvcResult rotated = mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/refresh"), newRefreshToken)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(cookieValue(refreshCookieHeader(rotated))).isNotBlank();

        // An old cookie from another device is dead (also trips reuse detection for safety).
        mockMvc.perform(trusted(withRefreshCookie(post("/api/v1/auth/refresh"), otherDevice.refreshToken())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", currentDevice.email(), "password", VALID_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", currentDevice.email(), "password", NEW_PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void change_password_requires_the_correct_current_password_and_policy_compliant_new_password() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "change-invalid");

        mockMvc.perform(bearer(
                        put("/api/v1/account/profile/password")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(TestSupport.json(body(
                                        "currentPassword", "WrongPass123", "newPassword", NEW_PASSWORD))),
                        customer.accessToken()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("currentPassword"));

        mockMvc.perform(bearer(
                        put("/api/v1/account/profile/password")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(TestSupport.json(body(
                                        "currentPassword", VALID_PASSWORD, "newPassword", "short1"))),
                        customer.accessToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("newPassword"));

        mockMvc.perform(bearer(
                        put("/api/v1/account/profile/password")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(TestSupport.json(body(
                                        "currentPassword", VALID_PASSWORD, "newPassword", "a1" + "\u00e9".repeat(36)))),
                        customer.accessToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("Password must be at most 72 bytes."));

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT token_version FROM users WHERE id = ?", Integer.class, customer.userId()))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM security_audit_log WHERE actor_user_id = ? AND action = 'PASSWORD_CHANGED'",
                        Integer.class,
                        customer.userId()))
                .isZero();

        // Session is untouched after failed attempts.
        mockMvc.perform(bearer(get("/api/v1/account/profile"), customer.accessToken()))
                .andExpect(status().isOk());
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", customer.email(), "password", VALID_PASSWORD)))
                .andExpect(status().isOk());
    }
}
