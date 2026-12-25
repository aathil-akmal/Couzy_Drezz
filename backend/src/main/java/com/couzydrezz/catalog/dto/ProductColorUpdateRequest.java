package com.couzydrezz.catalog.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ProductColorUpdateRequest(@Min(0) Integer displayOrder, @NotNull Boolean isActive) {}
