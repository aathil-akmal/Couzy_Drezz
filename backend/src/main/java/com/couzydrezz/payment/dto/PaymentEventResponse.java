package com.couzydrezz.payment.dto;

import java.time.Instant;

/** Safe projection of one processed/sanitised webhook event row (Section 9.8). */
public record PaymentEventResponse(
        long id,
        String provider,
        String providerEventId,
        String eventType,
        boolean signatureVerified,
        String processingResult,
        String payload,
        Instant receivedAt,
        Instant processedAt) {}
