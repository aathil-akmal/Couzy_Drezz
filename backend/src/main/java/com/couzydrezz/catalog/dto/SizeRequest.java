package com.couzydrezz.catalog.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SizeRequest(
        @NotBlank @Size(max = 20) @Pattern(regexp = "^[A-Za-z0-9-]+$") String code,
        @NotBlank @Size(max = 30) String label,
        @Min(0) Integer displayOrder,
        Boolean isActive) {}
