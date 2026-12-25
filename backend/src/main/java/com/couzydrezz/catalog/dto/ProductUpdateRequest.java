package com.couzydrezz.catalog.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record ProductUpdateRequest(
        @NotBlank @Size(max = 200) String name,
        @NotBlank @Size(max = 220) @Pattern(regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$") String slug,
        @NotNull Long categoryId,
        @Size(max = 500) String shortDescription,
        @NotBlank String description,
        @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal basePrice,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotNull Boolean isFeatured,
        @NotBlank @Pattern(regexp = "^(DRAFT|ACTIVE|ARCHIVED)$") String status,
        @NotNull @Min(0) Integer version) {}
