package com.couzydrezz.catalog.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ImageUpdateRequest(
        @NotBlank @Size(max = 255) String altText,
        Long productColorId,
        @Min(0) Integer displayOrder,
        @NotNull Boolean isPrimary) {}
