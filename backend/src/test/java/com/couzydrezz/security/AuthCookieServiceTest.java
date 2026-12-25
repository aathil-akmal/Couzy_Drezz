package com.couzydrezz.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.config.AuthProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthCookieServiceTest {

    @Test
    void secure_cookie_carries_all_required_attributes_and_no_domain() {
        AuthCookieService service = new AuthCookieService(properties(true));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.writeRefreshCookie(response, "opaque-refresh-value");

        String header = response.getHeader("Set-Cookie");
        assertThat(header)
                .startsWith("refresh_token=opaque-refresh-value;")
                .contains("Path=/api/v1/auth")
                .contains("Max-Age=1209600")
                .contains("Secure")
                .contains("HttpOnly")
                .contains("SameSite=Lax")
                .doesNotContain("Domain");
    }

    @Test
    void insecure_cookie_is_only_used_when_configured_for_local_development() {
        AuthCookieService service = new AuthCookieService(properties(false));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.writeRefreshCookie(response, "opaque-refresh-value");

        assertThat(response.getHeader("Set-Cookie")).doesNotContain("Secure");
    }

    @Test
    void clear_cookie_and_header_use_max_age_zero_and_same_scope() {
        AuthCookieService service = new AuthCookieService(properties(true));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.clearRefreshCookie(response);

        String header = response.getHeader("Set-Cookie");
        assertThat(header)
                .startsWith("refresh_token=;")
                .contains("Path=/api/v1/auth")
                .contains("Max-Age=0")
                .contains("HttpOnly")
                .contains("SameSite=Lax")
                .doesNotContain("Domain");
        assertThat(service.clearRefreshCookieHeader()).contains("Max-Age=0").contains("Path=/api/v1/auth");
    }

    private static AuthProperties properties(boolean cookieSecure) {
        return new AuthProperties(
                "couzy-drezz-api",
                "couzy-drezz-web",
                "unit-test-signing-key-with-at-least-32-bytes",
                "k1",
                "",
                "",
                Duration.ofMinutes(15),
                Duration.ofDays(14),
                Duration.ofMinutes(30),
                Duration.ofSeconds(60),
                cookieSecure,
                4,
                5,
                Duration.ofMinutes(15),
                3,
                10,
                Duration.ofHours(1),
                "http://localhost:5173");
    }
}
