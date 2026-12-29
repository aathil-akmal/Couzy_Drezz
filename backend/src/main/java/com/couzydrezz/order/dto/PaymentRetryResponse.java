package com.couzydrezz.order.dto;

import com.couzydrezz.payment.api.PaymentSummaryResponse;
import java.time.Instant;

/** Response from POST /account/orders/{orderNumber}/payments (Section 7.6). */
public record PaymentRetryResponse(String orderNumber, Instant stockReservedUntil, PaymentSummaryResponse payment) {}
