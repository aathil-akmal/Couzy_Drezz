package com.couzydrezz.auth.controller;

import com.couzydrezz.auth.dto.AuthResponse;
import com.couzydrezz.auth.dto.ForgotPasswordRequest;
import com.couzydrezz.auth.dto.LoginRequest;
import com.couzydrezz.auth.dto.RegisterRequest;
import com.couzydrezz.auth.dto.ResetPasswordRequest;
import com.couzydrezz.auth.service.AuthService;
import com.couzydrezz.auth.service.RefreshSessionService;
import com.couzydrezz.auth.service.SessionResult;
import com.couzydrezz.common.api.ProblemResponse;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.security.AuthCookieService;
import com.couzydrezz.security.OriginGuard;
import com.couzydrezz.security.RequestInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Authentication endpoints (Section 7.2). */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Registration, login, session refresh and password reset")
public class AuthController {

    private static final String PROBLEM_TYPE_BASE = "https://couzydrezz.example/problems/";

    private final AuthService authService;
    private final RefreshSessionService refreshSessionService;
    private final AuthCookieService cookieService;
    private final OriginGuard originGuard;
    private final RequestInfo requestInfo;

    public AuthController(
            AuthService authService,
            RefreshSessionService refreshSessionService,
            AuthCookieService cookieService,
            OriginGuard originGuard,
            RequestInfo requestInfo) {
        this.authService = authService;
        this.refreshSessionService = refreshSessionService;
        this.cookieService = cookieService;
        this.originGuard = originGuard;
        this.requestInfo = requestInfo;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a customer account and sign in immediately")
    @ApiResponses({
        @ApiResponse(
                responseCode = "201",
                description = "Account created; access token in body and refresh token in cookie",
                headers = @Header(name = "Set-Cookie", description = "refresh_token HttpOnly cookie")),
        @ApiResponse(
                responseCode = "400",
                description = "VALIDATION_FAILED",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class))),
        @ApiResponse(
                responseCode = "409",
                description = "REGISTRATION_CONFLICT",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    })
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        SessionResult session = authService.register(
                request, requestInfo.ip(httpRequest), RequestInfo.userAgent(httpRequest));
        cookieService.writeRefreshCookie(response, session.rawRefreshToken());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create("/api/v1/account/profile"))
                .body(session.response());
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate a customer or admin")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "Authenticated; access token in body and refresh token in cookie",
                headers = @Header(name = "Set-Cookie", description = "refresh_token HttpOnly cookie")),
        @ApiResponse(
                responseCode = "400",
                description = "VALIDATION_FAILED",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class))),
        @ApiResponse(
                responseCode = "401",
                description = "INVALID_CREDENTIALS",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class))),
        @ApiResponse(
                responseCode = "403",
                description = "ACCOUNT_DISABLED",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class))),
        @ApiResponse(
                responseCode = "429",
                description = "RATE_LIMITED with Retry-After",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    })
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        SessionResult session = authService.login(
                request, requestInfo.ip(httpRequest), RequestInfo.userAgent(httpRequest));
        cookieService.writeRefreshCookie(response, session.rawRefreshToken());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return ResponseEntity.ok(session.response());
    }

    @PostMapping("/refresh")
    @Operation(
            summary = "Rotate the refresh token and issue a new access token",
            description = "Requires the refresh_token cookie, X-Requested-With and an allowlisted Origin. "
                    + "Reuse of an already-rotated token revokes every family and bumps the user's token version.")
    @SecurityRequirement(name = "refreshCookie")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "Rotated; new access token in body and new refresh token in cookie",
                headers = @Header(name = "Set-Cookie", description = "rotated refresh_token HttpOnly cookie"),
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = AuthResponse.class))),
        @ApiResponse(
                responseCode = "401",
                description = "INVALID_TOKEN; clears the refresh cookie",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class))),
        @ApiResponse(
                responseCode = "403",
                description = "FORBIDDEN when Origin or X-Requested-With is not trusted",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    })
    public ResponseEntity<?> refresh(HttpServletRequest httpRequest, HttpServletResponse response) {
        originGuard.requireTrustedRequest(httpRequest);
        try {
            Optional<String> rawToken = cookieService.readRefreshCookie(httpRequest);
            if (rawToken.isEmpty()) {
                throw invalidToken();
            }
            SessionResult session = refreshSessionService.refresh(
                    rawToken.get(), requestInfo.ip(httpRequest), RequestInfo.userAgent(httpRequest));
            cookieService.writeRefreshCookie(response, session.rawRefreshToken());
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return ResponseEntity.ok(session.response());
        } catch (ApiException exception) {
            if (exception.getStatus() == HttpStatus.UNAUTHORIZED) {
                response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .header(HttpHeaders.SET_COOKIE, cookieService.clearRefreshCookieHeader())
                        .body(toProblem(exception, httpRequest));
            }
            throw exception;
        }
    }

    @PostMapping("/logout")
    @Operation(
            summary = "Revoke the current refresh token family and clear the cookie",
            description = "Idempotent: returns 204 even when the cookie is missing or already revoked.")
    @SecurityRequirement(name = "refreshCookie")
    @ApiResponses({
        @ApiResponse(
                responseCode = "204",
                description = "Logged out; refresh cookie cleared",
                headers = @Header(name = "Set-Cookie", description = "refresh_token cleared with Max-Age=0")),
        @ApiResponse(
                responseCode = "403",
                description = "FORBIDDEN when Origin or X-Requested-With is not trusted",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    })
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest, HttpServletResponse response) {
        originGuard.requireTrustedRequest(httpRequest);
        Optional<String> rawToken = cookieService.readRefreshCookie(httpRequest);
        refreshSessionService.logout(
                rawToken.orElse(null), requestInfo.ip(httpRequest), RequestInfo.userAgent(httpRequest));
        cookieService.clearRefreshCookie(response);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password/forgot")
    @Operation(summary = "Request a password-reset e-mail; always returns 202 when not rate limited")
    @ApiResponses({
        @ApiResponse(responseCode = "202", description = "Accepted for known and unknown e-mail addresses alike"),
        @ApiResponse(
                responseCode = "400",
                description = "VALIDATION_FAILED",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class))),
        @ApiResponse(
                responseCode = "429",
                description = "RATE_LIMITED (3 per e-mail per hour, 10 per IP per hour) with Retry-After",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    })
    public ResponseEntity<Void> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest) {
        authService.forgotPassword(
                request, requestInfo.ip(httpRequest), RequestInfo.userAgent(httpRequest));
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    @PostMapping("/password/reset")
    @Operation(
            summary = "Complete a password reset with a single-use token",
            description = "Revokes every refresh-token family and bumps the user's token version.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Password changed and all sessions revoked"),
        @ApiResponse(
                responseCode = "400",
                description = "VALIDATION_FAILED or INVALID_RESET_TOKEN (identical response for unknown, expired, used or superseded tokens)",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    })
    public ResponseEntity<Void> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request,
            HttpServletRequest httpRequest) {
        authService.resetPassword(
                request, requestInfo.ip(httpRequest), RequestInfo.userAgent(httpRequest));
        return ResponseEntity.noContent().build();
    }

    private static ApiException invalidToken() {
        return new ApiException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_TOKEN",
                "Invalid token",
                "The session is not valid.");
    }

    private static ProblemDetail toProblem(ApiException exception, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(exception.getStatus(), exception.getMessage());
        problem.setTitle(exception.getTitle());
        problem.setType(URI.create(
                PROBLEM_TYPE_BASE + exception.getCode().toLowerCase(Locale.ROOT).replace('_', '-')));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", exception.getCode());
        if (!exception.getFieldErrors().isEmpty()) {
            problem.setProperty("fieldErrors", exception.getFieldErrors());
        }
        return problem;
    }
}
