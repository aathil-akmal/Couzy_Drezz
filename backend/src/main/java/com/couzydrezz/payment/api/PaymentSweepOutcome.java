package com.couzydrezz.payment.api;

/**
 * Result of applying a retrieval status. {@code systemRefundId} is non-null
 * when a late success created a SYSTEM refund that may need a post-commit
 * gateway call.
 */
public record PaymentSweepOutcome(String processingResult, boolean changed, Long systemRefundId) {

    public static PaymentSweepOutcome unchanged() {
        return new PaymentSweepOutcome("UNCHANGED", false, null);
    }
}
