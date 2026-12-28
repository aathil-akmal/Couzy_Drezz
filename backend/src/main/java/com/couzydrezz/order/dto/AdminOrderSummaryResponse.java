package com.couzydrezz.order.dto;

import java.time.Instant;

/** Admin order queue row (Section 7.14). */
public record AdminOrderSummaryResponse(
        String orderNumber,
        String status,
        String paymentMethod,
        String currency,
        String grandTotal,
        int totalQuantity,
        Instant placedAt,
        Instant stockReservedUntil,
        long userId,
        String customerEmail,
        String customerName) {}
