package com.couzydrezz.catalog.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ProductColorCreateRequest(@NotNull Long colorId, @Min(0) Integer displayOrder) {}
