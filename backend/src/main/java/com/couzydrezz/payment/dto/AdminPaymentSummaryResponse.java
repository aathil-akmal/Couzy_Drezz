package com.couzydrezz.payment.dto;

import com.couzydrezz.common.api.Money;
import com.couzydrezz.payment.api.PaymentAttemptView;
import java.time.Instant;

/** One row in the admin payment monitoring list (Sections 7.15 and 9.8). */
public record AdminPaymentSummaryResponse(
        long id,
        long orderId,
        String orderNumber,
        String customerEmail,
        String provider,
        String providerReference,
        String status,
        String amount,
        String currency,
        String methodDetail,
        String failureCode,
        String failureMessage,
        Instant paidAt,
        Instant refundedAt,
        Instant createdAt,
        Instant updatedAt,
        boolean stuck,
        boolean refundPending,
        boolean chargeback) {

    public static AdminPaymentSummaryResponse from(
            PaymentAttemptView view,
            String orderNumber,
            String customerEmail,
            boolean stuck,
            boolean refundPending) {
        return new AdminPaymentSummaryResponse(
                view.id(),
                view.orderId(),
                orderNumber,
                customerEmail,
                view.provider(),
                view.providerReference(),
                view.status(),
                Money.format(view.amount()),
                view.currency(),
                view.methodDetail(),
                view.failureCode(),
                view.failureMessage(),
                view.paidAt(),
                view.refundedAt(),
                view.createdAt(),
                view.updatedAt(),
                stuck,
                refundPending,
                "CHARGEBACK".equals(view.status()));
    }
}
