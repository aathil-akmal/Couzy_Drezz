package com.couzydrezz.security;

import com.couzydrezz.config.AuthProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Refresh-cookie transport rules from Section 8.2: HttpOnly, SameSite=Lax,
 * Path=/api/v1/auth, no Domain attribute, Secure outside local development,
 * Max-Age equal to the configured refresh lifetime; logout sends Max-Age=0.
 */
@Component
public class AuthCookieService {

    public static final String REFRESH_COOKIE_NAME = "refresh_token";
    public static final String REFRESH_COOKIE_PATH = "/api/v1/auth";

    private final boolean secure;
    private final Duration refreshTokenTtl;

    public AuthCookieService(AuthProperties properties) {
        this.secure = properties.cookieSecure();
        this.refreshTokenTtl = properties.refreshTokenTtl() == null
                ? Duration.ofDays(14)
                : properties.refreshTokenTtl();
    }

    public void writeRefreshCookie(HttpServletResponse response, String rawRefreshToken) {
        ResponseCookie cookie = baseCookie(rawRefreshToken)
                .maxAge(refreshTokenTtl)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public void clearRefreshCookie(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, clearRefreshCookieHeader());
    }

    public String clearRefreshCookieHeader() {
        return baseCookie("").maxAge(Duration.ZERO).build().toString();
    }

    public Optional<String> readRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        return Arrays.stream(cookies)
                .filter(cookie -> REFRESH_COOKIE_NAME.equals(cookie.getName()))
                .map(Cookie::getValue)
                .filter(value -> value != null && !value.isBlank())
                .findFirst();
    }

    private ResponseCookie.ResponseCookieBuilder baseCookie(String value) {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path(REFRESH_COOKIE_PATH);
        // Domain is intentionally omitted: the cookie stays host-only.
    }
}
