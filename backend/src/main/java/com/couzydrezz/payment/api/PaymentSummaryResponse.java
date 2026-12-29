package com.couzydrezz.payment.api;

import com.couzydrezz.common.api.Money;

import java.time.Instant;

/** Neutral payment attempt view exposed on customer and admin order responses. */
public record PaymentSummaryResponse(
        long id,
        String provider,
        String providerReference,
        String status,
        String amount,
        String currency,
        String methodDetail,
        String redirectUrl,
        String failureCode,
        String failureMessage,
        Instant paidAt,
        Instant refundedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static PaymentSummaryResponse from(PaymentAttemptView view) {
        if (view == null) {
            return null;
        }
        return new PaymentSummaryResponse(
                view.id(),
                view.provider(),
                view.providerReference(),
                view.status(),
                Money.format(view.amount()),
                view.currency(),
                view.methodDetail(),
                view.redirectUrl(),
                view.failureCode(),
                view.failureMessage(),
                view.paidAt(),
                view.refundedAt(),
                view.createdAt(),
                view.updatedAt());
    }
}
