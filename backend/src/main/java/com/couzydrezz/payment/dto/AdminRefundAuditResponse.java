package com.couzydrezz.payment.dto;

import com.couzydrezz.auth.api.AuditEntry;
import java.time.Instant;

/** One audit row from a refund's confirmation history (Section 7.15). */
public record AdminRefundAuditResponse(
        long id, String action, Long actorUserId, String actorEmail, String detail, Instant createdAt) {

    public static AdminRefundAuditResponse from(AuditEntry entry) {
        return new AdminRefundAuditResponse(
                entry.id(),
                entry.action(),
                entry.actorUserId(),
                entry.actorEmail(),
                entry.detail(),
                entry.createdAt());
    }
}
