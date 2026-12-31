package com.couzydrezz.payment.api;

import com.couzydrezz.common.api.Money;
import java.time.Instant;

/** Neutral refund view exposed on admin order/payment/refund responses (Sections 7.14 and 7.15). */
public record RefundSummaryResponse(
        long id,
        long paymentId,
        long orderId,
        String amount,
        String currency,
        String mode,
        String status,
        String reason,
        String note,
        String origin,
        String providerReference,
        String providerStatus,
        Long requestedByUserId,
        Long confirmedByUserId,
        Instant confirmedAt,
        Instant createdAt,
        Instant updatedAt,
        String paymentProvider,
        String paymentProviderReference,
        boolean escalated,
        boolean flagged) {

    public static RefundSummaryResponse from(RefundView view) {
        if (view == null) {
            return null;
        }
        return new RefundSummaryResponse(
                view.id(),
                view.paymentId(),
                view.orderId(),
                Money.format(view.amount()),
                view.currency(),
                view.mode(),
                view.status(),
                view.reason(),
                view.note(),
                view.origin(),
                view.providerReference(),
                view.providerStatus(),
                view.requestedByUserId(),
                view.confirmedByUserId(),
                view.confirmedAt(),
                view.createdAt(),
                view.updatedAt(),
                view.paymentProvider(),
                view.paymentProviderReference(),
                view.escalated(),
                view.flagged());
    }
}
