package com.couzydrezz.payment.api;

import java.math.BigDecimal;
import java.time.Instant;

/** Neutral view of a refund row; provider payloads stay inside the adapter. */
public record RefundView(
        long id,
        long paymentId,
        long orderId,
        BigDecimal amount,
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
        boolean flagged) {}
