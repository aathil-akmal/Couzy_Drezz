package com.couzydrezz.auth.controller;

import com.couzydrezz.auth.dto.AuthResponse;
import com.couzydrezz.auth.dto.ChangePasswordRequest;
import com.couzydrezz.auth.service.AuthService;
import com.couzydrezz.auth.service.SessionResult;
import com.couzydrezz.common.api.ProblemResponse;
import com.couzydrezz.security.AuthCookieService;
import com.couzydrezz.security.AuthenticatedUser;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Password change endpoint (Section 8.5). Returns 200 with a fresh session body
 * and refresh cookie so the current device stays signed in while every other
 * family is revoked; documented deviation from Section 7.3's 204.
 */
@RestController
@RequestMapping("/api/v1/account/profile/password")
@Tag(name = "Account", description = "Customer profile and password")
public class PasswordController {

    private final AuthService authService;
    private final AuthCookieService cookieService;
    private final RequestInfo requestInfo;

    public PasswordController(
            AuthService authService, AuthCookieService cookieService, RequestInfo requestInfo) {
        this.authService = authService;
        this.cookieService = cookieService;
        this.requestInfo = requestInfo;
    }

    @PutMapping
    @Operation(
            summary = "Change the current user's password and issue a fresh session",
            description = "Bumps token_version and revokes all refresh-token families, then issues a new "
                    + "access token and refresh cookie for the current device. Returns 200 with the "
                    + "session body (documented deviation from the 204 in Section 7.3).")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "Password changed; fresh session returned",
                headers = @Header(name = "Set-Cookie", description = "new refresh_token HttpOnly cookie")),
        @ApiResponse(
                responseCode = "400",
                description = "VALIDATION_FAILED (policy or wrong currentPassword field error)",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class))),
        @ApiResponse(
                responseCode = "401",
                description = "INVALID_TOKEN or TOKEN_EXPIRED",
                content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemResponse.class)))
    })
    public ResponseEntity<AuthResponse> changePassword(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        SessionResult session = authService.changePassword(
                principal.userId(), request, requestInfo.ip(httpRequest), RequestInfo.userAgent(httpRequest));
        cookieService.writeRefreshCookie(response, session.rawRefreshToken());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return ResponseEntity.ok(session.response());
    }
}
