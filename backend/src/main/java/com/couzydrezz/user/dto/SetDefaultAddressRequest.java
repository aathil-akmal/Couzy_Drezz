package com.couzydrezz.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record SetDefaultAddressRequest(
        @NotBlank(message = "Type is required.")
                @Pattern(regexp = "^SHIPPING$|^BILLING$", message = "Type must be SHIPPING or BILLING.")
                String type) {}
