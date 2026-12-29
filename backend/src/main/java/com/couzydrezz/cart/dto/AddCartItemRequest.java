package com.couzydrezz.cart.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AddCartItemRequest(
        @NotNull(message = "Variant is required.") @Positive(message = "Variant is invalid.") Long variantId,
        @NotNull(message = "Quantity is required.")
                @Min(value = 1, message = "Quantity must be between 1 and 99.")
                @Max(value = 99, message = "Quantity must be between 1 and 99.")
                Integer quantity) {}
