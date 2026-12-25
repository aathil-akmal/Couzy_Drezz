package com.couzydrezz.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Registration body (Section 8.3); password rules are checked by {@code PasswordPolicy}. */
public record RegisterRequest(
        @NotBlank(message = "Email is required.")
                @Size(max = 254, message = "Email must be at most 254 characters.")
                String email,
        @NotBlank(message = "Password is required.")
                String password,
        @NotBlank(message = "First name is required.")
                @Size(max = 80, message = "First name must be at most 80 characters.")
                String firstName,
        @NotBlank(message = "Last name is required.")
                @Size(max = 80, message = "Last name must be at most 80 characters.")
                String lastName,
        @Size(max = 30, message = "Phone must be at most 30 characters.")
                @Pattern(
                        regexp = "^$|^07\\d{8}$|^\\+947\\d{8}$",
                        message = "Phone must be in 07XXXXXXXX or +947XXXXXXXX form.")
                String phone) {}
