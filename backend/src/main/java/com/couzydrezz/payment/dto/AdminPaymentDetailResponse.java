package com.couzydrezz.payment.dto;

import com.couzydrezz.payment.api.PaymentSummaryResponse;
import com.couzydrezz.payment.api.RefundSummaryResponse;
import java.time.Instant;
import java.util.List;

/** Admin payment detail: attempt, linked order summary, event timeline and refunds (Section 7.15). */
public record AdminPaymentDetailResponse(
        long id,
        long orderId,
        String provider,
        String providerReference,
        String status,
        String amount,
        String currency,
        String methodDetail,
        String redirectUrl,
        String failureCode,
        String failureMessage,
        String providerRefundReference,
        Instant paidAt,
        Instant refundedAt,
        Instant createdAt,
        Instant updatedAt,
        boolean stuck,
        boolean refundPending,
        boolean chargeback,
        AdminOrderSnapshotResponse order,
        List<PaymentSummaryResponse> attempts,
        List<PaymentEventResponse> events,
        List<RefundSummaryResponse> refunds) {

    public AdminPaymentDetailResponse {
        attempts = attempts == null ? List.of() : List.copyOf(attempts);
        events = events == null ? List.of() : List.copyOf(events);
        refunds = refunds == null ? List.of() : List.copyOf(refunds);
    }
}
