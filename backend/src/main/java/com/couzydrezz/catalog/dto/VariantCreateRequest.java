package com.couzydrezz.catalog.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record VariantCreateRequest(
        @NotNull Long productColorId,
        @NotNull Long sizeId,
        @NotBlank @Size(max = 64) String sku,
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal priceOverride,
        @Min(0) Integer initialStock) {}
