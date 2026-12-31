package com.couzydrezz.auth.service;

import com.couzydrezz.auth.api.AuditEntry;
import com.couzydrezz.auth.api.AuditRecorder;
import com.couzydrezz.auth.entity.SecurityAuditLogEntity;
import com.couzydrezz.auth.repository.SecurityAuditLogRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes append-only rows to {@code security_audit_log} (Section 4.11) and
 * exposes the published {@link AuditRecorder} port. Joins the caller's
 * transaction when one exists (the audit row's actor FK points at rows the
 * same transaction may be inserting or locking, so an independent transaction
 * would self-deadlock) and opens its own transaction when the caller is
 * non-transactional, as on login failures. Failure paths whose audits must
 * survive an exception either run outside a transaction or mark the exception
 * as non-rollback. Callers never pass raw tokens, cookies or passwords in
 * detail.
 */
@Service
public class AuthAuditService implements AuditRecorder {

    private final SecurityAuditLogRepository repository;
    private final Clock clock;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public AuthAuditService(SecurityAuditLogRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void record(
            Long actorUserId,
            String actorEmail,
            String action,
            String targetType,
            Long targetId,
            String ipAddress,
            String userAgent,
            Map<String, Object> detail) {
        Instant now = clock.instant();
        String detailJson = detail == null || detail.isEmpty() ? null : jsonMapper.writeValueAsString(detail);
        SecurityAuditLogEntity entity = new SecurityAuditLogEntity(
                actorUserId,
                truncate(actorEmail, 254),
                truncate(action, 60),
                truncate(targetType, 40),
                targetId,
                truncate(ipAddress, 45),
                truncate(userAgent, 255),
                detailJson,
                now);
        repository.save(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AuditEntry> findForTarget(String targetType, Long targetId) {
        if (targetType == null || targetId == null) {
            return List.of();
        }
        return repository.findByTargetTypeAndTargetIdOrderByIdAsc(targetType, targetId).stream()
                .map(AuthAuditService::toEntry)
                .toList();
    }

    private static AuditEntry toEntry(SecurityAuditLogEntity entity) {
        return new AuditEntry(
                entity.getId(),
                entity.getActorUserId(),
                entity.getActorEmail(),
                entity.getAction(),
                entity.getTargetType(),
                entity.getTargetId(),
                entity.getIpAddress(),
                entity.getUserAgent(),
                entity.getDetail(),
                entity.getCreatedAt());
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
