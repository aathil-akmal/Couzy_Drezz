package com.couzydrezz.auth.service;

import com.couzydrezz.auth.dto.ChangePasswordRequest;
import com.couzydrezz.auth.dto.ForgotPasswordRequest;
import com.couzydrezz.auth.dto.LoginRequest;
import com.couzydrezz.auth.dto.RegisterRequest;
import com.couzydrezz.auth.dto.ResetPasswordRequest;
import com.couzydrezz.auth.entity.PasswordResetTokenEntity;
import com.couzydrezz.auth.repository.PasswordResetTokenRepository;
import com.couzydrezz.auth.repository.RefreshTokenRepository;
import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.common.exception.RateLimitException;
import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.notification.NotificationOutboxService;
import com.couzydrezz.security.EmailNormalizer;
import com.couzydrezz.security.PasswordHasher;
import com.couzydrezz.security.PasswordPolicy;
import com.couzydrezz.user.api.UserAccountService;
import com.couzydrezz.user.api.UserCredentials;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registration, login, password change, forgot-password and reset-password
 * flows (Sections 7.2, 8.3 and 8.5) with audit rows for every outcome.
 */
@Service
public class AuthService {

    private final UserAccountService userAccountService;
    private final PasswordHasher passwordHasher;
    private final TokenGenerator tokenGenerator;
    private final RefreshSessionService refreshSessionService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final NotificationOutboxService notificationOutboxService;
    private final AuthAuditService auditService;
    private final LoginThrottle loginThrottle;
    private final ResetRateLimiter resetRateLimiter;
    private final AuthProperties properties;
    private final Clock clock;

    public AuthService(
            UserAccountService userAccountService,
            PasswordHasher passwordHasher,
            TokenGenerator tokenGenerator,
            RefreshSessionService refreshSessionService,
            RefreshTokenRepository refreshTokenRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            NotificationOutboxService notificationOutboxService,
            AuthAuditService auditService,
            LoginThrottle loginThrottle,
            ResetRateLimiter resetRateLimiter,
            AuthProperties properties,
            Clock clock) {
        this.userAccountService = userAccountService;
        this.passwordHasher = passwordHasher;
        this.tokenGenerator = tokenGenerator;
        this.refreshSessionService = refreshSessionService;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.notificationOutboxService = notificationOutboxService;
        this.auditService = auditService;
        this.loginThrottle = loginThrottle;
        this.resetRateLimiter = resetRateLimiter;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public SessionResult register(RegisterRequest request, String ipAddress, String userAgent) {
        String email = EmailNormalizer.normalize(request.email());
        if (!EmailNormalizer.isValid(email)) {
            throw validationFailed("email", "Email address is not valid.");
        }
        PasswordPolicy.validate(request.password(), "password");
        String passwordHash = passwordHasher.hash(request.password());
        UserCredentials user = userAccountService.registerCustomer(
                email,
                passwordHash,
                request.firstName(),
                request.lastName(),
                request.phone());
        auditService.record(
                user.id(),
                user.email(),
                "ACCOUNT_REGISTERED",
                "USER",
                user.id(),
                ipAddress,
                userAgent,
                Map.of("emailVerification", "OFF"));
        return refreshSessionService.issueNewFamily(user, ipAddress, userAgent);
    }

    public SessionResult login(LoginRequest request, String ipAddress, String userAgent) {
        String email = EmailNormalizer.normalize(request.email());
        Optional<Long> retryAfter = loginThrottle.retryAfterSeconds(ipAddress, email);
        if (retryAfter.isPresent()) {
            auditService.record(
                    null,
                    email,
                    "LOGIN_FAILURE",
                    null,
                    null,
                    ipAddress,
                    userAgent,
                    Map.of("reason", "RATE_LIMITED"));
            throw new RateLimitException(retryAfter.get());
        }

        Optional<UserCredentials> maybeUser = userAccountService.findByEmail(email);
        if (maybeUser.isEmpty()) {
            passwordHasher.matchesDummy(request.password());
            loginThrottle.recordFailure(ipAddress, email);
            auditService.record(
                    null,
                    email,
                    "LOGIN_FAILURE",
                    null,
                    null,
                    ipAddress,
                    userAgent,
                    Map.of("reason", "BAD_CREDENTIALS"));
            throw invalidCredentials();
        }

        UserCredentials user = maybeUser.get();
        if (!passwordHasher.matches(request.password(), user.passwordHash())) {
            loginThrottle.recordFailure(ipAddress, email);
            auditService.record(
                    user.id(),
                    email,
                    "LOGIN_FAILURE",
                    null,
                    null,
                    ipAddress,
                    userAgent,
                    Map.of("reason", "BAD_CREDENTIALS"));
            throw invalidCredentials();
        }
        if (!user.isActive()) {
            auditService.record(
                    user.id(),
                    email,
                    "LOGIN_FAILURE",
                    null,
                    null,
                    ipAddress,
                    userAgent,
                    Map.of("reason", "ACCOUNT_DISABLED"));
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_DISABLED",
                    "Account disabled",
                    "This account has been disabled.");
        }

        loginThrottle.reset(ipAddress, email);
        auditService.record(
                user.id(),
                user.email(),
                "LOGIN_SUCCESS",
                null,
                null,
                ipAddress,
                userAgent,
                Map.of("method", "password"));
        return refreshSessionService.issueNewFamily(user, ipAddress, userAgent);
    }

    @Transactional
    public SessionResult changePassword(
            long userId, ChangePasswordRequest request, String ipAddress, String userAgent) {
        UserCredentials user = userAccountService
                .findById(userId)
                .orElseThrow(AuthService::invalidToken);
        if (!passwordHasher.matches(request.currentPassword(), user.passwordHash())) {
            throw validationFailed("currentPassword", "Current password is incorrect.");
        }
        PasswordPolicy.validate(request.newPassword(), "newPassword");

        Instant now = clock.instant();
        String newPasswordHash = passwordHasher.hash(request.newPassword());
        UserCredentials updated =
                userAccountService.updatePasswordAndIncrementVersion(userId, newPasswordHash);
        refreshTokenRepository.revokeAllActiveForUser(userId, now);
        auditService.record(
                userId,
                updated.email(),
                "PASSWORD_CHANGED",
                "USER",
                userId,
                ipAddress,
                userAgent,
                Map.of("otherSessionsRevoked", true));
        return refreshSessionService.issueNewFamily(updated, ipAddress, userAgent);
    }

    @Transactional(noRollbackFor = RateLimitException.class)
    public void forgotPassword(ForgotPasswordRequest request, String ipAddress, String userAgent) {
        String email = EmailNormalizer.normalize(request.email());
        String ipKey = ipAddress == null ? "" : ipAddress;
        Optional<Long> retryAfter = resetRateLimiter.tryAcquire(email, ipKey);
        if (retryAfter.isPresent()) {
            auditService.record(
                    null,
                    email,
                    "PASSWORD_RESET_REQUESTED",
                    null,
                    null,
                    ipAddress,
                    userAgent,
                    Map.of("reason", "RATE_LIMITED"));
            throw new RateLimitException(retryAfter.get());
        }

        Optional<UserCredentials> maybeUser = userAccountService.findByEmail(email);
        if (maybeUser.isEmpty()) {
            auditService.record(
                    null,
                    email,
                    "PASSWORD_RESET_REQUESTED",
                    null,
                    null,
                    ipAddress,
                    userAgent,
                    Map.of("accountFound", false));
            return;
        }

        UserCredentials user = maybeUser.get();
        Instant now = clock.instant();
        passwordResetTokenRepository.supersedeAllForUser(user.id(), now);
        String rawToken = tokenGenerator.generateRawToken();
        String tokenHash = TokenGenerator.sha256Hex(rawToken);
        PasswordResetTokenEntity token = new PasswordResetTokenEntity(
                user.id(), tokenHash, now.plus(resetTokenTtl()), ipAddress, now);
        passwordResetTokenRepository.saveAndFlush(token);
        notificationOutboxService.enqueuePasswordReset(
                user.id(), user.email(), buildResetUrl(rawToken), tokenHash.substring(0, 12));
        auditService.record(
                user.id(),
                user.email(),
                "PASSWORD_RESET_REQUESTED",
                "USER",
                user.id(),
                ipAddress,
                userAgent,
                Map.of("accountFound", true));
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request, String ipAddress, String userAgent) {
        PasswordPolicy.validate(request.newPassword(), "newPassword");
        Instant now = clock.instant();
        String tokenHash = TokenGenerator.sha256Hex(request.token());
        PasswordResetTokenEntity token = passwordResetTokenRepository
                .findByTokenHashForUpdate(tokenHash)
                .orElseThrow(AuthService::invalidResetToken);
        if (token.isUsed() || !token.getExpiresAt().isAfter(now)) {
            throw invalidResetToken();
        }
        UserCredentials user = userAccountService
                .findById(token.getUserId())
                .orElseThrow(AuthService::invalidResetToken);
        token.markUsed(now);
        passwordResetTokenRepository.save(token);

        String newPasswordHash = passwordHasher.hash(request.newPassword());
        userAccountService.updatePasswordAndIncrementVersion(user.id(), newPasswordHash);
        refreshTokenRepository.revokeAllActiveForUser(user.id(), now);
        auditService.record(
                user.id(),
                user.email(),
                "PASSWORD_RESET_COMPLETED",
                "USER",
                user.id(),
                ipAddress,
                userAgent,
                Map.of("tokenId", token.getId()));
    }

    private String buildResetUrl(String rawToken) {
        String base = properties.webBaseUrl() == null || properties.webBaseUrl().isBlank()
                ? "http://localhost:5173"
                : properties.webBaseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/reset-password?token=" + rawToken;
    }

    private Duration resetTokenTtl() {
        return properties.resetTokenTtl() == null ? Duration.ofMinutes(30) : properties.resetTokenTtl();
    }

    private static ApiException validationFailed(String field, String message) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more fields are invalid.",
                List.of(new FieldViolation(field, message)));
    }

    private static ApiException invalidCredentials() {
        return new ApiException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_CREDENTIALS",
                "Invalid credentials",
                "Invalid email or password.");
    }

    private static ApiException invalidToken() {
        return new ApiException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_TOKEN",
                "Invalid token",
                "The session is not valid.");
    }

    private static ApiException invalidResetToken() {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "INVALID_RESET_TOKEN",
                "Invalid reset token",
                "This password reset link is invalid or has expired.");
    }
}
