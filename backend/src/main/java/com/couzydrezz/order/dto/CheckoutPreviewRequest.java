package com.couzydrezz.order.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Body for POST /checkout/preview (Section 7.6). Client sends address IDs only. */
public record CheckoutPreviewRequest(
        @NotNull(message = "Shipping address is required.")
                @Positive(message = "Shipping address is invalid.")
                Long shippingAddressId,
        @Positive(message = "Billing address is invalid.") Long billingAddressId) {}
