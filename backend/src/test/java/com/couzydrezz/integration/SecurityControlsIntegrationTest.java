package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.ALLOWED_ORIGIN;
import static com.couzydrezz.support.TestSupport.VALID_PASSWORD;
import static com.couzydrezz.support.TestSupport.cookieValue;
import static com.couzydrezz.support.TestSupport.jsonPost;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.refreshCookieHeader;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static com.couzydrezz.support.TestSupport.trusted;
import static com.couzydrezz.support.TestSupport.withRefreshCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import jakarta.servlet.http.Cookie;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class SecurityControlsIntegrationTest extends AbstractMySqlIntegrationTest {

    private static void assertSecurityHeaders(org.springframework.mock.web.MockHttpServletResponse response) {
        assertThat(response.getHeader("Strict-Transport-Security")).isEqualTo("max-age=31536000; includeSubDomains");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("strict-origin-when-cross-origin");
        String csp = response.getHeader("Content-Security-Policy");
        assertThat(csp)
                .contains("default-src 'self'")
                .contains("script-src 'self'")
                .contains("img-src 'self' data:")
                .doesNotContain("unsafe-eval")
                .doesNotContain("unsafe-inline");
    }

    @Test
    void security_headers_are_present_on_success_and_problem_responses() throws Exception {
        MvcResult health = mockMvc.perform(get("/api/v1/health")).andExpect(status().isOk()).andReturn();
        assertSecurityHeaders(health.getResponse());

        MvcResult unauthorized = mockMvc.perform(get("/api/v1/account/profile"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertSecurityHeaders(unauthorized.getResponse());

        MvcResult notFound = mockMvc.perform(get("/api/v1/products/missing"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andReturn();
        assertSecurityHeaders(notFound.getResponse());

        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "headers");
        MvcResult forbidden = mockMvc.perform(com.couzydrezz.support.TestSupport.bearer(
                        get("/api/v1/admin/probe"), customer.accessToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andReturn();
        assertSecurityHeaders(forbidden.getResponse());
    }

    @Test
    void credentialed_cors_allows_only_configured_origin_and_x_requested_with_header() throws Exception {
        mockMvc.perform(options("/api/v1/auth/refresh")
                        .header("Origin", ALLOWED_ORIGIN)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type,x-requested-with"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED_ORIGIN))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andExpect(header().string(
                        "Access-Control-Allow-Headers",
                        org.hamcrest.Matchers.containsStringIgnoringCase("X-Requested-With")));

        MvcResult foreign = mockMvc.perform(options("/api/v1/auth/refresh")
                        .header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type,x-requested-with"))
                .andExpect(status().isForbidden())
                .andReturn();
        assertThat(foreign.getResponse().getHeader("Access-Control-Allow-Origin")).isNull();
    }

    @Test
    void origin_and_custom_header_are_required_for_both_refresh_and_logout() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "origin");
        for (String path : new String[] {"/api/v1/auth/refresh", "/api/v1/auth/logout"}) {
            mockMvc.perform(withRefreshCookie(post(path), customer.refreshToken()))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mockMvc.perform(withRefreshCookie(post(path), customer.refreshToken())
                            .header("Origin", "https://evil.example")
                            .header("X-Requested-With", "XMLHttpRequest"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withRefreshCookie(post(path), customer.refreshToken())
                            .header("Origin", ALLOWED_ORIGIN))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withRefreshCookie(post(path), customer.refreshToken())
                            .header("X-Requested-With", "XMLHttpRequest"))
                    .andExpect(status().isForbidden());
        }
        // The refused calls did not consume the refresh token.
        mockMvc.perform(trusted(withRefreshCookie(post("/api/v1/auth/refresh"), customer.refreshToken())))
                .andExpect(status().isOk());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void responses_and_logs_never_contain_passwords_tokens_or_hashes(CapturedOutput output) throws Exception {
        String email = TestSupport.uniqueEmail("redaction");
        MvcResult registered = mockMvc.perform(jsonPost(
                        "/api/v1/auth/register",
                        TestSupport.body(
                                "email", email,
                                "password", VALID_PASSWORD,
                                "firstName", "Red",
                                "lastName", "Action")))
                .andExpect(status().isCreated())
                .andReturn();
        String accessToken = parse(registered).get("accessToken").asString();
        String refreshToken = cookieValue(refreshCookieHeader(registered));
        assertThat(registered.getResponse().getContentAsString())
                .doesNotContain(refreshToken)
                .doesNotContain(VALID_PASSWORD)
                .doesNotContain("$2a$")
                .doesNotContain("passwordHash");

        MvcResult refreshed = mockMvc.perform(trusted(
                        withRefreshCookie(post("/api/v1/auth/refresh"), refreshToken)))
                .andExpect(status().isOk())
                .andReturn();
        String rotatedAccessToken = parse(refreshed).get("accessToken").asString();
        String rotatedRefreshToken = cookieValue(refreshCookieHeader(refreshed));
        String rotatedBody = refreshed.getResponse().getContentAsString();
        assertThat(rotatedBody)
                .doesNotContain(rotatedRefreshToken)
                .doesNotContain(refreshToken)
                .doesNotContain(VALID_PASSWORD)
                .doesNotContain("$2a$");
        assertThat(refreshed.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .allSatisfy(header -> assertThat(header).doesNotContain(VALID_PASSWORD));

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/forgot", TestSupport.body("email", email)))
                .andExpect(status().isAccepted());
        String resetUrl = (String) notificationSender
                .lastPasswordReset()
                .orElseThrow()
                .payload()
                .get("resetUrl");
        Matcher matcher = Pattern.compile("token=([A-Za-z0-9_-]+)").matcher(resetUrl);
        assertThat(matcher.find()).isTrue();
        String resetToken = matcher.group(1);
        String newPassword = "ResetPass987";

        MvcResult failedReset = mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset",
                        TestSupport.body("token", "wrong-" + resetToken, "newPassword", newPassword)))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(failedReset.getResponse().getContentAsString())
                .doesNotContain(resetToken)
                .doesNotContain(newPassword);

        mockMvc.perform(jsonPost(
                        "/api/v1/auth/password/reset",
                        TestSupport.body("token", resetToken, "newPassword", newPassword)))
                .andExpect(status().isNoContent());

        String combinedOutput = output.getOut() + output.getErr();
        assertThat(combinedOutput)
                .doesNotContain(VALID_PASSWORD)
                .doesNotContain(newPassword)
                .doesNotContain(accessToken)
                .doesNotContain(refreshToken)
                .doesNotContain(rotatedAccessToken)
                .doesNotContain(rotatedRefreshToken)
                .doesNotContain(resetToken)
                .doesNotContain(resetUrl);
    }

    @Test
    void problem_responses_use_problem_json_and_do_not_echo_invalid_tokens() throws Exception {
        String badToken = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.bad-signature-value";
        MvcResult result = mockMvc.perform(get("/api/v1/account/profile")
                        .header("Authorization", "Bearer " + badToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
                .andExpect(jsonPath("$.instance").value("/api/v1/account/profile"))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(badToken);
        assertThat(result.getResponse().getHeaders("Set-Cookie")).isEmpty();
    }

    @Test
    void invalid_body_media_type_and_method_use_stable_problem_codes() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        mockMvc.perform(jsonPost("/api/v1/auth/login", "{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
}
