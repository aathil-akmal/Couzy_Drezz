package com.couzydrezz.auth.api;

import java.time.Instant;

/** Safe projection of one security_audit_log row (never contains secrets). */
public record AuditEntry(
        long id,
        Long actorUserId,
        String actorEmail,
        String action,
        String targetType,
        Long targetId,
        String ipAddress,
        String userAgent,
        String detail,
        Instant createdAt) {}
