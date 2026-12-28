package com.couzydrezz.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Outcome chosen on the local fake gateway page (Phase 3 demo/test adapter only). */
public record FakeGatewaySimulationRequest(
        @NotBlank(message = "Outcome is required.")
                @Pattern(regexp = "SUCCESS|FAILED|CANCELLED", message = "Outcome must be SUCCESS, FAILED or CANCELLED.")
                String outcome) {}
