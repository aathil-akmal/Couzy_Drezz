package com.couzydrezz.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body for POST /api/v1/admin/orders/{orderNumber}/ship (Section 7.14). */
public record ShipOrderRequest(
        @NotBlank(message = "Carrier is required.") @Size(max = 80, message = "Carrier must be at most 80 characters.")
                String carrier,
        @NotBlank(message = "Tracking number is required.") @Size(max = 100, message = "Tracking number must be at most 100 characters.")
                String trackingNumber,
        @Size(max = 500, message = "Tracking URL must be at most 500 characters.") String trackingUrl) {}
