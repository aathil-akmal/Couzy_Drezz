package com.couzydrezz.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Create/replace body for a Sri Lankan customer address (Sections 4.2 and 7.3). */
public record AddressRequest(
        @Size(max = 30, message = "Label must be at most 30 characters.") String label,
        @NotBlank(message = "Recipient name is required.")
                @Size(max = 160, message = "Recipient name must be at most 160 characters.")
                String recipientName,
        @NotBlank(message = "Phone is required.")
                @Pattern(regexp = "^(?:07\\d{8}|\\+947\\d{8})$", message = "Phone must be in 07XXXXXXXX or +947XXXXXXXX form.")
                String phone,
        @NotBlank(message = "Address line 1 is required.")
                @Size(max = 200, message = "Address line 1 must be at most 200 characters.")
                String line1,
        @Size(max = 200, message = "Address line 2 must be at most 200 characters.") String line2,
        @NotBlank(message = "Province is required.")
                @Size(max = 100, message = "Province must be at most 100 characters.")
                String province,
        @NotBlank(message = "District is required.")
                @Size(max = 100, message = "District must be at most 100 characters.")
                String district,
        @NotBlank(message = "City is required.")
                @Size(max = 100, message = "City must be at most 100 characters.")
                String city,
        @NotBlank(message = "Postal code is required.")
                @Pattern(regexp = "^\\d{5}$", message = "Postal code must be exactly five digits.")
                String postalCode,
        @Pattern(regexp = "^LK$", message = "Country code must be LK; Sri Lanka is the only supported country.")
                String countryCode,
        Boolean isDefaultShipping,
        Boolean isDefaultBilling) {}
