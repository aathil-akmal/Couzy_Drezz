package com.couzydrezz.order.dto;

import com.couzydrezz.order.entity.OrderAddressEntity;

/** Immutable order address snapshot (Section 6.5). */
public record OrderAddressResponse(
        String recipientName,
        String phone,
        String line1,
        String line2,
        String province,
        String district,
        String city,
        String postalCode,
        String countryCode) {

    public static OrderAddressResponse from(OrderAddressEntity entity) {
        return new OrderAddressResponse(
                entity.getRecipientName(),
                entity.getPhone(),
                entity.getLine1(),
                entity.getLine2(),
                entity.getProvince(),
                entity.getDistrict(),
                entity.getCity(),
                entity.getPostalCode(),
                entity.getCountryCode());
    }
}
