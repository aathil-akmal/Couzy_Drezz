package com.couzydrezz.security;

import com.couzydrezz.user.api.UserStateLookup;
import com.couzydrezz.user.api.UserStateView;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Validates {@code Authorization: Bearer} access tokens. After signature and
 * claim checks it consults the 60-second cached user state: a bumped
 * {@code ver}, a missing account or a disabled account leaves the request
 * unauthenticated (401 at the entry point). Admin paths re-check account status
 * explicitly and return 403 ACCOUNT_DISABLED for a disabled admin (Sections 8.1,
 * 8.5 and 8.6). Invalid tokens on public paths are ignored so a stale token
 * cannot break public browsing.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ADMIN_PATH_PREFIX = "/api/v1/admin/";

    private final JwtService jwtService;
    private final UserStateLookup userStateLookup;

    public JwtAuthenticationFilter(JwtService jwtService, UserStateLookup userStateLookup) {
        this.jwtService = jwtService;
        this.userStateLookup = userStateLookup;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        SecurityContextHolder.clearContext();
        String header = request.getHeader(AUTHORIZATION);
        if (header == null || header.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            request.setAttribute(
                    ProblemAuthenticationEntryPoint.ERROR_CODE_ATTRIBUTE,
                    ProblemAuthenticationEntryPoint.INVALID_TOKEN);
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(BEARER_PREFIX.length()).trim();
        JwtService.ParsedAccessToken parsed;
        try {
            parsed = jwtService.parse(token);
        } catch (JwtService.TokenValidationException exception) {
            request.setAttribute(
                    ProblemAuthenticationEntryPoint.ERROR_CODE_ATTRIBUTE,
                    exception.isExpired()
                            ? ProblemAuthenticationEntryPoint.TOKEN_EXPIRED
                            : ProblemAuthenticationEntryPoint.INVALID_TOKEN);
            filterChain.doFilter(request, response);
            return;
        }

        Optional<UserStateView> state = userStateLookup.findState(parsed.userId());
        if (state.isEmpty() || !state.get().isActive()) {
            if (isAdminPath(request) && state.isPresent()) {
                ProblemResponseWriter.write(
                        response,
                        HttpServletResponse.SC_FORBIDDEN,
                        "ACCOUNT_DISABLED",
                        "Account disabled",
                        "This account has been disabled.",
                        request.getRequestURI());
                return;
            }
            request.setAttribute(
                    ProblemAuthenticationEntryPoint.ERROR_CODE_ATTRIBUTE,
                    ProblemAuthenticationEntryPoint.INVALID_TOKEN);
            filterChain.doFilter(request, response);
            return;
        }
        if (state.get().tokenVersion() != parsed.tokenVersion()) {
            request.setAttribute(
                    ProblemAuthenticationEntryPoint.ERROR_CODE_ATTRIBUTE,
                    ProblemAuthenticationEntryPoint.INVALID_TOKEN);
            filterChain.doFilter(request, response);
            return;
        }

        List<SimpleGrantedAuthority> authorities = parsed.roles().stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
        AuthenticatedUser principal = new AuthenticatedUser(
                parsed.userId(),
                parsed.roles(),
                parsed.tokenVersion(),
                parsed.tokenId(),
                parsed.expiresAt());
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
        filterChain.doFilter(request, response);
    }

    private static boolean isAdminPath(HttpServletRequest request) {
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        return path.startsWith(ADMIN_PATH_PREFIX);
    }
}
