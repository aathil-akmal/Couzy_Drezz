package com.couzydrezz.auth.api;

import java.util.List;
import java.util.Map;

/**
 * Published audit port (Section 4.11). Other modules write append-only
 * security_audit_log rows through this interface; the implementation joins the
 * caller's transaction when one exists.
 */
public interface AuditRecorder {

    void record(
            Long actorUserId,
            String actorEmail,
            String action,
            String targetType,
            Long targetId,
            String ipAddress,
            String userAgent,
            Map<String, Object> detail);

    /** Audit rows recorded against one target, oldest first; used for confirmation history. */
    List<AuditEntry> findForTarget(String targetType, Long targetId);
}
