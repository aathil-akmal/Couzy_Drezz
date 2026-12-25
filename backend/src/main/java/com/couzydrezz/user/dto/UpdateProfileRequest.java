package com.couzydrezz.user.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * PATCH body for the customer profile (Section 7.3). Omitted fields stay
 * unchanged; an empty phone clears it. Free-text fields are stored as supplied
 * and escaped on output by the SPA, never interpreted as HTML.
 */
public record UpdateProfileRequest(
        @Size(max = 80, message = "First name must be at most 80 characters.")
                @Pattern(regexp = ".*\\S.*", message = "First name must not be blank.")
                String firstName,
        @Size(max = 80, message = "Last name must be at most 80 characters.")
                @Pattern(regexp = ".*\\S.*", message = "Last name must not be blank.")
                String lastName,
        @Size(max = 30, message = "Phone must be at most 30 characters.")
                @Pattern(
                        regexp = "^$|^07\\d{8}$|^\\+947\\d{8}$",
                        message = "Phone must be in 07XXXXXXXX or +947XXXXXXXX form.")
                String phone) {}
