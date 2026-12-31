package com.couzydrezz.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body for POST /api/v1/fake-gateway/payments/{paymentReference}/refund-outcome (fake adapter only). */
public record FakeGatewayRefundOutcomeRequest(
        @NotBlank(message = "Outcome is required.")
                @Pattern(
                        regexp = "ACCEPTED|CONFIRMED|REJECTED|TIMEOUT",
                        message = "Outcome must be ACCEPTED, CONFIRMED, REJECTED or TIMEOUT.")
                String outcome) {}
