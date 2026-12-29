package com.couzydrezz.payment.api;

import java.math.BigDecimal;

/** Command to create a PENDING payment attempt inside checkout/payment-retry transactions. */
public record PaymentAttemptCommand(
        long orderId,
        BigDecimal amount,
        String currency,
        String paymentMethod,
        String idempotencyKey,
        String idempotencyRequestHash) {}
