package com.couzydrezz.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Security headers from Section 8.8 on every response: HSTS, nosniff,
 * Referrer-Policy and a Content Security Policy that permits only the site's
 * own scripts and the configured image CDN origin.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityHeadersFilter extends OncePerRequestFilter {

    private final String contentSecurityPolicy;

    public SecurityHeadersFilter(@Value("${CDN_BASE_URL:}") String imageCdnUrl) {
        String imgSources = "'self' data:";
        String trimmedCdn = imageCdnUrl == null ? "" : imageCdnUrl.trim();
        if (!trimmedCdn.isEmpty()) {
            imgSources = imgSources + " " + trimmedCdn;
        }
        this.contentSecurityPolicy = "default-src 'self'; "
                + "script-src 'self'; "
                + "style-src 'self'; "
                + "img-src " + imgSources + "; "
                + "font-src 'self'; "
                + "connect-src 'self'; "
                + "object-src 'none'; "
                + "base-uri 'self'; "
                + "frame-ancestors 'none'";
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        response.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        response.setHeader("Content-Security-Policy", contentSecurityPolicy);
        filterChain.doFilter(request, response);
    }

    public String contentSecurityPolicy() {
        return contentSecurityPolicy;
    }
}
