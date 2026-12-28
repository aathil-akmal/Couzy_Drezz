package com.couzydrezz.order.api;

import java.math.BigDecimal;
import java.time.Instant;

/** Order snapshot handed to the payment module for webhook validation and transitions. */
public record OrderPaymentContext(
        long orderId,
        String orderNumber,
        long userId,
        String status,
        String paymentMethod,
        BigDecimal grandTotal,
        String currency,
        Instant stockReservedUntil) {}
