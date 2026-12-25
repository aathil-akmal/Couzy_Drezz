package com.couzydrezz.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Authenticated-but-forbidden requests return 403 as application/problem+json
 * (Phase 0 carry-over; Section 8.6 expects customers calling admin routes to
 * receive 403).
 */
public class ProblemAccessDeniedHandler implements AccessDeniedHandler {

    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {
        ProblemResponseWriter.write(
                response,
                HttpServletResponse.SC_FORBIDDEN,
                "FORBIDDEN",
                "Access denied",
                "You do not have permission to perform this action.",
                request.getRequestURI());
    }
}
