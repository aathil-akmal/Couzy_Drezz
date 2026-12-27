package com.couzydrezz.catalog.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record VariantUpdateRequest(
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal priceOverride,
        @NotNull Boolean isActive,
        @NotNull @Min(0) Integer version) {}
