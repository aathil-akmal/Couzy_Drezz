package com.couzydrezz.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * Anonymous access to a protected path returns 401 as application/problem+json
 * with a stable code (Phase 0 carry-over, Sections 7.17 and 8.6).
 */
public class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {

    public static final String ERROR_CODE_ATTRIBUTE = "com.couzydrezz.security.authErrorCode";
    public static final String TOKEN_EXPIRED = "TOKEN_EXPIRED";
    public static final String INVALID_TOKEN = "INVALID_TOKEN";

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        Object attribute = request.getAttribute(ERROR_CODE_ATTRIBUTE);
        String code = TOKEN_EXPIRED.equals(attribute) ? TOKEN_EXPIRED : INVALID_TOKEN;
        if (TOKEN_EXPIRED.equals(code)) {
            ProblemResponseWriter.write(
                    response,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    TOKEN_EXPIRED,
                    "Token expired",
                    "The access token has expired.",
                    request.getRequestURI());
        } else {
            ProblemResponseWriter.write(
                    response,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    INVALID_TOKEN,
                    "Invalid token",
                    "Authentication is required.",
                    request.getRequestURI());
        }
    }
}
