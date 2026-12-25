package com.couzydrezz.auth.service;

import com.couzydrezz.auth.dto.AuthResponse;
import com.couzydrezz.auth.dto.AuthUser;
import com.couzydrezz.auth.entity.RefreshTokenEntity;
import com.couzydrezz.auth.repository.RefreshTokenRepository;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.security.JwtService;
import com.couzydrezz.user.api.UserAccountService;
import com.couzydrezz.user.api.UserCredentials;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refresh-token lifecycle (Section 8.4): opaque 256-bit tokens stored as
 * SHA-256, rotated on every use in one transaction, family tracking, reuse
 * detection with whole-family and all-session revocation plus token-version
 * bump, and logout of a single family (Section 8.5).
 */
@Service
public class RefreshSessionService {

    private static final Logger log = LoggerFactory.getLogger(RefreshSessionService.class);

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserAccountService userAccountService;
    private final JwtService jwtService;
    private final TokenGenerator tokenGenerator;
    private final AuthAuditService auditService;
    private final AuthProperties properties;
    private final Clock clock;

    public RefreshSessionService(
            RefreshTokenRepository refreshTokenRepository,
            UserAccountService userAccountService,
            JwtService jwtService,
            TokenGenerator tokenGenerator,
            AuthAuditService auditService,
            AuthProperties properties,
            Clock clock) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.userAccountService = userAccountService;
        this.jwtService = jwtService;
        this.tokenGenerator = tokenGenerator;
        this.auditService = auditService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public SessionResult issueNewFamily(UserCredentials user, String ipAddress, String userAgent) {
        return issueInFamily(user, UUID.randomUUID().toString(), ipAddress, userAgent);
    }

    /**
     * Rotates the presented refresh token. An already-revoked/replaced token is
     * treated as reuse: the family and every active session of the user are
     * revoked, the token version is bumped, an audit row and a
     * REFRESH_REUSE_DETECTED log event are written, and the caller receives 401.
     * {@code noRollbackFor} keeps those security changes committed although an
     * exception signals the 401.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public SessionResult refresh(String rawRefreshToken, String ipAddress, String userAgent) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw invalidToken();
        }
        String presentedHash = TokenGenerator.sha256Hex(rawRefreshToken);
        Instant now = clock.instant();
        RefreshTokenEntity token = refreshTokenRepository
                .findByTokenHashForUpdate(presentedHash)
                .orElseThrow(RefreshSessionService::invalidToken);

        if (token.isRevokedOrReplaced()) {
            long userId = token.getUserId();
            long tokenId = token.getId();
            String familyId = token.getFamilyId();
            refreshTokenRepository.revokeFamily(familyId, now);
            refreshTokenRepository.revokeAllActiveForUser(userId, now);
            userAccountService.incrementTokenVersion(userId);
            String email = userAccountService.findById(userId).map(UserCredentials::email).orElse(null);
            auditService.record(
                    userId,
                    email,
                    "REFRESH_REUSED",
                    "REFRESH_TOKEN",
                    tokenId,
                    ipAddress,
                    userAgent,
                    Map.of("familyId", familyId));
            log.warn("REFRESH_REUSE_DETECTED userId={} familyId={} tokenId={}", userId, familyId, tokenId);
            throw invalidToken();
        }

        if (!token.getExpiresAt().isAfter(now)) {
            throw invalidToken();
        }
        UserCredentials user = userAccountService
                .findById(token.getUserId())
                .orElseThrow(RefreshSessionService::invalidToken);
        if (!user.isActive() || user.tokenVersion() != token.getTokenVersion()) {
            throw invalidToken();
        }

        String newRawToken = tokenGenerator.generateRawToken();
        String newHash = TokenGenerator.sha256Hex(newRawToken);
        RefreshTokenEntity replacement = new RefreshTokenEntity(
                user.id(),
                newHash,
                token.getFamilyId(),
                user.tokenVersion(),
                now.plus(refreshTokenTtl()),
                ipAddress,
                userAgent,
                now);
        refreshTokenRepository.saveAndFlush(replacement);
        token.replaceWith(replacement.getId(), now);
        refreshTokenRepository.save(token);

        JwtService.IssuedAccessToken accessToken =
                jwtService.issueAccessToken(user.id(), user.roles(), user.tokenVersion());
        AuthResponse response = new AuthResponse(
                accessToken.token(), accessToken.expiresInSeconds(), AuthUser.from(user));
        return new SessionResult(response, newRawToken);
    }

    /** Revokes only the presented token's family; missing/unknown cookies are a no-op. */
    @Transactional
    public void logout(String rawRefreshToken, String ipAddress, String userAgent) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        Optional<RefreshTokenEntity> found =
                refreshTokenRepository.findByTokenHashForUpdate(TokenGenerator.sha256Hex(rawRefreshToken));
        if (found.isEmpty()) {
            return;
        }
        RefreshTokenEntity token = found.get();
        long userId = token.getUserId();
        long tokenId = token.getId();
        String familyId = token.getFamilyId();
        refreshTokenRepository.revokeFamily(familyId, now);
        String email = userAccountService.findById(userId).map(UserCredentials::email).orElse(null);
        auditService.record(
                userId,
                email,
                "LOGOUT",
                "REFRESH_TOKEN",
                tokenId,
                ipAddress,
                userAgent,
                Map.of("familyId", familyId));
    }

    private SessionResult issueInFamily(
            UserCredentials user, String familyId, String ipAddress, String userAgent) {
        Instant now = clock.instant();
        String rawToken = tokenGenerator.generateRawToken();
        RefreshTokenEntity token = new RefreshTokenEntity(
                user.id(),
                TokenGenerator.sha256Hex(rawToken),
                familyId,
                user.tokenVersion(),
                now.plus(refreshTokenTtl()),
                ipAddress,
                userAgent,
                now);
        refreshTokenRepository.saveAndFlush(token);
        JwtService.IssuedAccessToken accessToken =
                jwtService.issueAccessToken(user.id(), user.roles(), user.tokenVersion());
        AuthResponse response = new AuthResponse(
                accessToken.token(), accessToken.expiresInSeconds(), AuthUser.from(user));
        return new SessionResult(response, rawToken);
    }

    private Duration refreshTokenTtl() {
        return properties.refreshTokenTtl() == null ? Duration.ofDays(14) : properties.refreshTokenTtl();
    }

    private static ApiException invalidToken() {
        return new ApiException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_TOKEN",
                "Invalid token",
                "The session is not valid.");
    }
}
