package com.couzydrezz.security;

import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Defence-in-depth CSRF check for cookie-bearing auth calls (Section 8.2):
 * refresh and logout require {@code X-Requested-With: XMLHttpRequest} and an
 * {@code Origin} header present in the configured allowlist.
 */
@Component
public class OriginGuard {

    private static final String REQUESTED_WITH = "X-Requested-With";
    private static final String XML_HTTP_REQUEST = "XMLHttpRequest";
    private static final String ORIGIN = "Origin";

    private final List<String> allowedOrigins;

    public OriginGuard(AppProperties appProperties) {
        this.allowedOrigins = appProperties.cors().allowedOrigins().stream()
                .map(OriginGuard::normalizeOrigin)
                .toList();
    }

    public void requireTrustedRequest(HttpServletRequest request) {
        String requestedWith = request.getHeader(REQUESTED_WITH);
        String origin = request.getHeader(ORIGIN);
        if (!XML_HTTP_REQUEST.equals(requestedWith)
                || origin == null
                || origin.isBlank()
                || !allowedOrigins.contains(normalizeOrigin(origin))) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Request blocked",
                    "The request origin or header is not allowed for this operation.");
        }
    }

    private static String normalizeOrigin(String origin) {
        String trimmed = origin == null ? "" : origin.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.toLowerCase(java.util.Locale.ROOT);
    }
}
