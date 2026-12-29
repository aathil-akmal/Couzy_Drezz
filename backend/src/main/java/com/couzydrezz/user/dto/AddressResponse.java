package com.couzydrezz.user.dto;

import com.couzydrezz.user.api.AddressSnapshot;
import java.time.Instant;

public record AddressResponse(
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
        boolean isDefaultShipping,
        boolean isDefaultBilling,
        Instant createdAt,
        Instant updatedAt) {

    public static AddressResponse from(AddressSnapshot snapshot) {
        return new AddressResponse(
                snapshot.id(),
                snapshot.label(),
                snapshot.recipientName(),
                snapshot.phone(),
                snapshot.line1(),
                snapshot.line2(),
                snapshot.province(),
                snapshot.district(),
                snapshot.city(),
                snapshot.postalCode(),
                snapshot.countryCode(),
                snapshot.defaultShipping(),
                snapshot.defaultBilling(),
                snapshot.createdAt(),
                snapshot.updatedAt());
    }
}
