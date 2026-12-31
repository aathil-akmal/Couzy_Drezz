package com.couzydrezz.payment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Body for POST /api/v1/admin/payments/{id}/refunds (Sections 7.15 and 9.6). */
public record CreateRefundRequest(
        @NotBlank(message = "Reason is required.") @Size(max = 500, message = "Reason must be at most 500 characters.")
                String reason,
        @DecimalMin(value = "0.01", message = "Amount must be positive.") BigDecimal amount,
        @Size(max = 500, message = "Note must be at most 500 characters.") String note) {}
