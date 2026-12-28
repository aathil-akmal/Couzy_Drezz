package com.couzydrezz.user.api;

import java.time.Instant;

/** Immutable address view exposed to other modules for checkout snapshots. */
public record AddressSnapshot(
        long id,
        String label,
        String recipientName,
        String phone,
        String line1,
        String line2,
        String province,
        String district,
        String city,
        String postalCode,
        String countryCode,
        boolean defaultShipping,
        boolean defaultBilling,
        Instant createdAt,
        Instant updatedAt) {}
