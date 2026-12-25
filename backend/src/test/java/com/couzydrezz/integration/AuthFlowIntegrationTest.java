package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.ALLOWED_ORIGIN;
import static com.couzydrezz.support.TestSupport.VALID_PASSWORD;
import static com.couzydrezz.support.TestSupport.accessToken;
import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.cookieValue;
import static com.couzydrezz.support.TestSupport.jsonPost;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.refreshCookieHeader;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static com.couzydrezz.support.TestSupport.trusted;
import static com.couzydrezz.support.TestSupport.uniqueEmail;
import static com.couzydrezz.support.TestSupport.withRefreshCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.auth.service.TokenGenerator;
import com.couzydrezz.support.TestSupport;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

class AuthFlowIntegrationTest extends AbstractMySqlIntegrationTest {

    @Test
    void register_normalises_email_signs_in_immediately_and_sets_secure_cookie_attributes() throws Exception {
        String rawEmail = "  Mixed.Case+Tag-" + System.nanoTime() + "@Example.COM  ";
        String normalizedEmail = rawEmail.trim().toLowerCase();
        String rawRefreshCookie = null;

        MvcResult result = mockMvc.perform(jsonPost(
                        "/api/v1/auth/register",
                        body(
                                "email", rawEmail,
                                "password", VALID_PASSWORD,
                                "firstName", "  Amaya  ",
                                "lastName", "Perera",
                                "phone", "0712345678")))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/account/profile"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.email").value(normalizedEmail))
                .andExpect(jsonPath("$.user.firstName").value("Amaya"))
                .andExpect(jsonPath("$.user.lastName").value("Perera"))
                .andExpect(jsonPath("$.user.roles[0]").value("CUSTOMER"))
                .andReturn();

        String setCookie = refreshCookieHeader(result);
        assertThat(setCookie).isNotNull();
        rawRefreshCookie = cookieValue(setCookie);
        assertThat(rawRefreshCookie).isNotBlank().hasSize(43);
        assertThat(setCookie)
                .contains("Path=/api/v1/auth")
                .contains("HttpOnly")
                .contains("SameSite=Lax")
                .contains("Max-Age=1209600")
                .doesNotContain("Secure")
                .doesNotContain("Domain");

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody)
                .doesNotContain(rawRefreshCookie)
                .doesNotContain("passwordHash")
                .doesNotContain("password_hash")
                .doesNotContain(VALID_PASSWORD)
                .doesNotContain("$2a$");
        assertThat(parse(result).get("user").has("passwordHash")).isFalse();

        long userId = parse(result).get("user").get("id").asLong();
        Map<String, Object> userRow = jdbcTemplate.queryForMap(
                "SELECT email, password_hash, status, token_version FROM users WHERE id = ?", userId);
        assertThat(userRow.get("email")).isEqualTo(normalizedEmail);
        assertThat(userRow.get("status")).isEqualTo("ACTIVE");
        assertThat(userRow.get("token_version")).isEqualTo(0);
        assertThat((String) userRow.get("password_hash")).startsWith("$2a$12$");

        List<String> roles = jdbcTemplate.queryForList(
                "SELECT r.name FROM roles r JOIN user_roles ur ON ur.role_id = r.id WHERE ur.user_id = ?",
                String.class,
                userId);
        assertThat(roles).containsExactly("CUSTOMER");

        Map<String, Object> tokenRow = jdbcTemplate.queryForMap(
                "SELECT token_hash, token_version FROM refresh_tokens WHERE user_id = ?", userId);
        String storedHash = (String) tokenRow.get("token_hash");
        assertThat(storedHash).hasSize(64).isEqualTo(TokenGenerator.sha256Hex(rawRefreshCookie));
        assertThat(storedHash).isNotEqualTo(rawRefreshCookie);
        assertThat(tokenRow.get("token_version")).isEqualTo(0);
        Integer rawTokenRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class, rawRefreshCookie);
        assertThat(rawTokenRows).isZero();

        Integer auditRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_log WHERE actor_user_id = ? AND action = 'ACCOUNT_REGISTERED'",
                Integer.class,
                userId);
        assertThat(auditRows).isEqualTo(1);

        mockMvc.perform(bearer(get("/api/v1/account/profile"), accessToken(result)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.email").value(normalizedEmail))
                .andExpect(jsonPath("$.phone").value("0712345678"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        assertThat(rawRefreshCookie).isNotBlank();
    }

    @Test
    void register_rejects_duplicate_email_generically_and_invalid_bodies_with_field_errors() throws Exception {
        String email = uniqueEmail("duplicate");
        String payload = TestSupport.json(body(
                "email", email,
                "password", VALID_PASSWORD,
                "firstName", "First",
                "lastName", "Customer"));
        mockMvc.perform(jsonPost("/api/v1/auth/register", payload)).andExpect(status().isCreated());

        MvcResult duplicate = mockMvc.perform(jsonPost(
                        "/api/v1/auth/register",
                        payload.replace(email, "  " + email.toUpperCase() + "  ")))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("REGISTRATION_CONFLICT"))
                .andExpect(jsonPath("$.title").value("Registration failed"))
                .andReturn();
        assertThat(parse(duplicate).get("detail").asString())
                .isEqualTo("An account with this email cannot be registered.");
        assertThat(duplicate.getResponse().getContentAsString().toLowerCase()).doesNotContain("already exists");
        assertThat(duplicate.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/register",
                        body(
                                "email", uniqueEmail("weak"),
                                "password", "short1",
                                "firstName", "First",
                                "lastName", "Customer")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"));

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/register",
                        body(
                                "email", "not-an-email",
                                "password", VALID_PASSWORD,
                                "firstName", "First",
                                "lastName", "Customer")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"));

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/register",
                        body(
                                "email", uniqueEmail("phone"),
                                "password", VALID_PASSWORD,
                                "firstName", "First",
                                "lastName", "Customer",
                                "phone", "12345")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("phone"));

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/register",
                        body(
                                "email", uniqueEmail("blank"),
                                "password", VALID_PASSWORD,
                                "firstName", "",
                                "lastName", "Customer")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("firstName"));
    }

    @Test
    void profile_patch_updates_only_the_authenticated_user_and_keeps_free_text_inert() throws Exception {
        TestSupport.CustomerSession first = registerCustomer(mockMvc, "profile-a");
        TestSupport.CustomerSession second = registerCustomer(mockMvc, "profile-b");
        String scriptPayload = "<script>alert('x')</script> **markdown**";

        mockMvc.perform(bearer(
                        patch("/api/v1/account/profile")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(TestSupport.json(body(
                                        "firstName", scriptPayload,
                                        "lastName", "  Fernando ",
                                        "phone", "+94771234567"))),
                        first.accessToken()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.firstName").value(scriptPayload))
                .andExpect(jsonPath("$.lastName").value("Fernando"))
                .andExpect(jsonPath("$.phone").value("+94771234567"));

        mockMvc.perform(bearer(get("/api/v1/account/profile"), first.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value(scriptPayload));

        mockMvc.perform(bearer(get("/api/v1/account/profile"), second.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(second.email()))
                .andExpect(jsonPath("$.firstName").value("Test"));

        mockMvc.perform(bearer(
                        patch("/api/v1/account/profile")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(TestSupport.json(body("phone", ""))),
                        first.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").doesNotExist());

        mockMvc.perform(bearer(
                        patch("/api/v1/account/profile")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(TestSupport.json(body("phone", "0112345678"))),
                        first.accessToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("phone"));

        mockMvc.perform(get("/api/v1/account/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void login_normalises_email_returns_generic_failures_and_blocks_disabled_only_after_correct_password()
            throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "login");
        long userId = customer.userId();

        MvcResult loginResult = mockMvc.perform(jsonPost(
                        "/api/v1/auth/login",
                        body("email", "  " + customer.email().toUpperCase() + "  ", "password", VALID_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.email").value(customer.email()))
                .andExpect(jsonPath("$.user.roles[0]").value("CUSTOMER"))
                .andReturn();
        assertThat(refreshCookieHeader(loginResult)).contains("HttpOnly").contains("Path=/api/v1/auth");

        MvcResult wrongPassword = mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", customer.email(), "password", "WrongPass123")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn();
        MvcResult unknownEmail = mockMvc.perform(jsonPost(
                        "/api/v1/auth/login",
                        body("email", uniqueEmail("missing"), "password", "WrongPass123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn();
        assertThat(parse(unknownEmail).get("title")).isEqualTo(parse(wrongPassword).get("title"));
        assertThat(parse(unknownEmail).get("detail")).isEqualTo(parse(wrongPassword).get("detail"));
        assertThat(parse(unknownEmail).get("type")).isEqualTo(parse(wrongPassword).get("type"));
        assertThat(wrongPassword.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
        assertThat(unknownEmail.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();

        jdbcTemplate.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", userId);
        userStateCache.clear();

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", customer.email(), "password", "WrongPass123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", customer.email(), "password", VALID_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

        List<String> failureReasons = jdbcTemplate.queryForList(
                "SELECT JSON_UNQUOTE(JSON_EXTRACT(detail, '$.reason')) FROM security_audit_log "
                        + "WHERE action = 'LOGIN_FAILURE' AND (actor_user_id = ? OR actor_email = ?) ORDER BY id",
                String.class,
                userId,
                customer.email());
        assertThat(failureReasons).contains("BAD_CREDENTIALS", "ACCOUNT_DISABLED");

        Integer successRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_log WHERE action = 'LOGIN_SUCCESS' AND actor_user_id = ?",
                Integer.class,
                userId);
        assertThat(successRows).isGreaterThanOrEqualTo(1);

        String auditDetail = jdbcTemplate.queryForObject(
                "SELECT CAST(detail AS CHAR) FROM security_audit_log WHERE actor_user_id = ? ORDER BY id LIMIT 1",
                String.class,
                userId);
        assertThat(auditDetail).doesNotContain(VALID_PASSWORD);
    }

    @Test
    void failed_logins_are_throttled_per_ip_and_email_and_success_clears_the_counter() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "throttle");
        String ip = "10.9.9.1";

        for (int attempt = 1; attempt <= 5; attempt++) {
            mockMvc.perform(jsonPost(
                            "/api/v1/auth/login", body("email", customer.email(), "password", "WrongPass123"))
                            .with(request -> {
                                request.setRemoteAddr(ip);
                                return request;
                            }))
                    .andExpect(status().isUnauthorized());
        }

        MvcResult throttled = mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", customer.email(), "password", VALID_PASSWORD))
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"))
                .andReturn();
        long retryAfter = Long.parseLong(throttled.getResponse().getHeader("Retry-After"));
        assertThat(retryAfter).isBetween(1L, 900L);
        assertThat(throttled.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();

        // Same email from another IP is unaffected.
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", customer.email(), "password", VALID_PASSWORD))
                        .with(request -> {
                            request.setRemoteAddr("10.9.9.2");
                            return request;
                        }))
                .andExpect(status().isOk());

        Integer rateLimitedAudits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_log WHERE action = 'LOGIN_FAILURE' AND actor_email = ? "
                        + "AND JSON_UNQUOTE(JSON_EXTRACT(detail, '$.reason')) = 'RATE_LIMITED'",
                Integer.class,
                customer.email());
        assertThat(rateLimitedAudits).isEqualTo(1);

        // A successful login clears earlier failures for the same (IP, email) key.
        TestSupport.CustomerSession second = registerCustomer(mockMvc, "throttle-clear");
        String secondIp = "10.9.9.3";
        for (int attempt = 1; attempt <= 4; attempt++) {
            mockMvc.perform(jsonPost(
                            "/api/v1/auth/login", body("email", second.email(), "password", "WrongPass123"))
                            .with(request -> {
                                request.setRemoteAddr(secondIp);
                                return request;
                            }))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", second.email(), "password", VALID_PASSWORD))
                        .with(request -> {
                            request.setRemoteAddr(secondIp);
                            return request;
                        }))
                .andExpect(status().isOk());
        for (int attempt = 1; attempt <= 4; attempt++) {
            mockMvc.perform(jsonPost(
                            "/api/v1/auth/login", body("email", second.email(), "password", "WrongPass123"))
                            .with(request -> {
                                request.setRemoteAddr(secondIp);
                                return request;
                            }))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", second.email(), "password", VALID_PASSWORD))
                        .with(request -> {
                            request.setRemoteAddr(secondIp);
                            return request;
                        }))
                .andExpect(status().isOk());
    }

    @Test
    void forwarded_for_is_ignored_for_login_throttling_by_default() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "throttle-xff");
        String ip = "10.9.10.1";

        for (int attempt = 1; attempt <= 5; attempt++) {
            int hop = attempt;
            mockMvc.perform(jsonPost(
                            "/api/v1/auth/login", body("email", customer.email(), "password", "WrongPass123"))
                            .header("X-Forwarded-For", "203.0.113." + hop)
                            .with(request -> {
                                request.setRemoteAddr(ip);
                                return request;
                            }))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", customer.email(), "password", VALID_PASSWORD))
                        .header("X-Forwarded-For", "203.0.113.99")
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        List<String> recordedIps = jdbcTemplate.queryForList(
                "SELECT ip_address FROM security_audit_log WHERE actor_email = ? AND action = 'LOGIN_FAILURE'",
                String.class,
                customer.email());
        assertThat(recordedIps).isNotEmpty().containsOnly(ip);
    }

    @Test
    void logout_revokes_only_the_current_family_clears_the_cookie_and_is_idempotent() throws Exception {
        TestSupport.CustomerSession familyOne = registerCustomer(mockMvc, "logout");
        TestSupport.CustomerSession familyTwo =
                TestSupport.login(mockMvc, familyOne.email(), VALID_PASSWORD);
        assertThat(familyTwo.refreshToken()).isNotEqualTo(familyOne.refreshToken());

        MvcResult logout = mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/logout"), familyOne.refreshToken())))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn();
        String clearCookie = refreshCookieHeader(logout);
        assertThat(clearCookie)
                .contains("Max-Age=0")
                .contains("Path=/api/v1/auth")
                .contains("HttpOnly")
                .contains("SameSite=Lax");

        Integer activeFamilyOne = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ? AND family_id = "
                        + "(SELECT family_id FROM refresh_tokens WHERE token_hash = ?) AND revoked_at IS NULL",
                Integer.class,
                familyOne.userId(),
                TokenGenerator.sha256Hex(familyOne.refreshToken()));
        assertThat(activeFamilyOne).isZero();

        Integer activeFamilyTwo = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE token_hash = ? AND revoked_at IS NULL",
                Integer.class,
                TokenGenerator.sha256Hex(familyTwo.refreshToken()));
        assertThat(activeFamilyTwo).isEqualTo(1);

        // The other device still refreshes normally.
        mockMvc.perform(trusted(withRefreshCookie(post("/api/v1/auth/refresh"), familyTwo.refreshToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        // Replaying logout with an already-revoked cookie is still 204 (idempotent).
        mockMvc.perform(trusted(withRefreshCookie(post("/api/v1/auth/logout"), familyOne.refreshToken())))
                .andExpect(status().isNoContent());

        // Missing cookie is also 204 and still clears the cookie.
        MvcResult noCookie = mockMvc.perform(trusted(post("/api/v1/auth/logout")))
                .andExpect(status().isNoContent())
                .andReturn();
        assertThat(refreshCookieHeader(noCookie)).contains("Max-Age=0");

        Integer logoutAudits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_log WHERE action = 'LOGOUT' AND actor_user_id = ?",
                Integer.class,
                familyOne.userId());
        assertThat(logoutAudits).isGreaterThanOrEqualTo(1);
    }

    @Test
    void refresh_requires_cookie_and_trusted_origin_and_rotates_the_token() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "refresh");
        String original = customer.refreshToken();

        mockMvc.perform(withRefreshCookie(post("/api/v1/auth/refresh"), original))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .header("Origin", "http://evil.example")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(new Cookie("refresh_token", original)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .header("Origin", ALLOWED_ORIGIN)
                        .cookie(new Cookie("refresh_token", original)))
                .andExpect(status().isForbidden());

        MvcResult missingCookie = mockMvc.perform(trusted(post("/api/v1/auth/refresh")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
                .andReturn();
        assertThat(refreshCookieHeader(missingCookie)).contains("Max-Age=0");

        MvcResult rotated = mockMvc.perform(trusted(withRefreshCookie(post("/api/v1/auth/refresh"), original)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.email").value(customer.email()))
                .andReturn();
        String rotatedToken = cookieValue(refreshCookieHeader(rotated));
        assertThat(rotatedToken).isNotBlank().isNotEqualTo(original);

        String oldHash = TokenGenerator.sha256Hex(original);
        String newHash = TokenGenerator.sha256Hex(rotatedToken);
        Map<String, Object> oldRow = jdbcTemplate.queryForMap(
                "SELECT id, revoked_at, replaced_by_id, family_id FROM refresh_tokens WHERE token_hash = ?", oldHash);
        Map<String, Object> newRow = jdbcTemplate.queryForMap(
                "SELECT id, revoked_at, replaced_by_id, family_id FROM refresh_tokens WHERE token_hash = ?", newHash);
        assertThat(oldRow.get("revoked_at")).isNotNull();
        assertThat(oldRow.get("replaced_by_id")).isEqualTo(newRow.get("id"));
        assertThat(oldRow.get("family_id")).isEqualTo(newRow.get("family_id"));
        assertThat(newRow.get("revoked_at")).isNull();

        mockMvc.perform(bearer(get("/api/v1/account/profile"), accessToken(rotated)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customer.userId()));
    }
}
