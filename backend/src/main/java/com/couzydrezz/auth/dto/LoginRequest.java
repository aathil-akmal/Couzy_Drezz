package com.couzydrezz.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "Email is required.")
                @Size(max = 254, message = "Email must be at most 254 characters.")
                String email,
        @NotBlank(message = "Password is required.")
                String password) {}
