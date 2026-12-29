package com.couzydrezz.payment.api;

import java.math.BigDecimal;
import java.time.Instant;

/** Neutral view of one payment attempt; provider payloads stay inside the adapter. */
public record PaymentAttemptView(
        long id,
        long orderId,
        String provider,
        String providerReference,
        String status,
        BigDecimal amount,
        String currency,
        String methodDetail,
        String redirectUrl,
        String failureCode,
        String failureMessage,
        String idempotencyKey,
        String idempotencyRequestHash,
        Instant paidAt,
        Instant refundedAt,
        Instant createdAt,
        Instant updatedAt,
        int version) {}
