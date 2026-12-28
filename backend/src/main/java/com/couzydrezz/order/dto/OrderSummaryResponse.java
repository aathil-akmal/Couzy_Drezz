package com.couzydrezz.order.dto;

import java.time.Instant;

/** Customer order history row (Section 7.6). */
public record OrderSummaryResponse(
        String orderNumber,
        String status,
        String paymentMethod,
        String currency,
        String grandTotal,
        int totalQuantity,
        Instant placedAt,
        Instant stockReservedUntil,
        String paymentStatus) {}
