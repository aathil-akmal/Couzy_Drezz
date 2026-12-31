package com.couzydrezz.payment.service;

import com.couzydrezz.payment.entity.PaymentEntity;
import java.time.Instant;

/**
 * Pure stuck-attempt selection rules for the admin payment monitoring list and
 * detail (Sections 9.5 and 9.8). A PENDING online attempt is stuck once the
 * five-minute pending-payment sweep threshold has passed; a REFUND_PENDING
 * payment is stuck once it has stayed in that state for more than 24 hours.
 */
public final class PaymentMonitoringRules {

    private PaymentMonitoringRules() {}

    public static boolean isStuck(
            String status,
            Instant createdAt,
            Instant updatedAt,
            Instant pendingCutoff,
            Instant refundPendingCutoff) {
        if (PaymentEntity.STATUS_PENDING.equals(status)) {
            return createdAt != null && !createdAt.isAfter(pendingCutoff);
        }
        if (PaymentEntity.STATUS_REFUND_PENDING.equals(status)) {
            return updatedAt != null && !updatedAt.isAfter(refundPendingCutoff);
        }
        return false;
    }
}
