package com.couzydrezz.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record InventoryAdjustmentRequest(
        @NotNull Long variantId,
        @NotBlank @Pattern(regexp = "^(STOCK_IN|ADJUSTMENT)$") String type,
        @NotNull Integer onHandDelta,
        @Size(max = 255) String reason) {}
