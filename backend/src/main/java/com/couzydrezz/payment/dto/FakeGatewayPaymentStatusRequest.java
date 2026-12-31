package com.couzydrezz.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Body for POST /api/v1/fake-gateway/payments/{paymentReference}/status (fake adapter only). */
public record FakeGatewayPaymentStatusRequest(
        @NotBlank(message = "Outcome is required.")
                @Pattern(regexp = "PAID|FAILED|CANCELLED|PENDING", message = "Outcome must be PAID, FAILED, CANCELLED or PENDING.")
                String outcome) {}
