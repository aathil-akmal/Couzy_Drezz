package com.couzydrezz.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** Body for POST /account/orders (Section 7.6). Prices and totals are never accepted from clients. */
public record PlaceOrderRequest(
        @NotNull(message = "Shipping address is required.")
                @Positive(message = "Shipping address is invalid.")
                Long shippingAddressId,
        @Positive(message = "Billing address is invalid.") Long billingAddressId,
        @NotBlank(message = "Payment method is required.")
                @Pattern(regexp = "COD|ONLINE", message = "Payment method must be COD or ONLINE.")
                String paymentMethod) {}
