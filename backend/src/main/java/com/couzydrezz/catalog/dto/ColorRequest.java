package com.couzydrezz.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ColorRequest(
        @NotBlank @Size(max = 60) String name,
        @NotBlank @Size(max = 60) @Pattern(regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$") String slug,
        @NotBlank @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String hexCode,
        Boolean isActive) {}
