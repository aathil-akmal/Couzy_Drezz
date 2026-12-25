package com.couzydrezz.catalog.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SizeUpdateRequest(
        @NotBlank @Size(max = 30) String label, @Min(0) Integer displayOrder, Boolean isActive) {}
