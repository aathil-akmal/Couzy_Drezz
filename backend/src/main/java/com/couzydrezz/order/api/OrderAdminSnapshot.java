package com.couzydrezz.order.api;

import java.math.BigDecimal;
import java.time.Instant;

/** Order summary exposed to payment administration and refund detail (Section 7.15). */
public record OrderAdminSnapshot(
        long orderId,
        String orderNumber,
        long userId,
        String status,
        String paymentMethod,
        String currency,
        BigDecimal grandTotal,
        Instant placedAt,
        Instant confirmedAt,
        Instant shippedAt,
        Instant deliveredAt,
        Instant cancelledAt,
        String cancellationReason,
        String customerEmail,
        String customerName) {}
