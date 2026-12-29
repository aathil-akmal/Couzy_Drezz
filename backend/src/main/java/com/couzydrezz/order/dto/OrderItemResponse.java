package com.couzydrezz.order.dto;

import com.couzydrezz.common.api.Money;
import com.couzydrezz.order.entity.OrderItemEntity;

/** Snapshot order line with review eligibility derived per item (Sections 6.5 and 10.5). */
public record OrderItemResponse(
        long id,
        long variantId,
        String productName,
        String productSlug,
        String variantSku,
        String colorName,
        String sizeLabel,
        String imageUrl,
        String unitPrice,
        int quantity,
        String lineTotal,
        boolean reviewEligible) {

    public static OrderItemResponse from(OrderItemEntity entity, boolean delivered) {
        return new OrderItemResponse(
                entity.getId(),
                entity.getVariantId(),
                entity.getProductName(),
                entity.getProductSlug(),
                entity.getVariantSku(),
                entity.getColorName(),
                entity.getSizeLabel(),
                entity.getImageUrl(),
                Money.format(entity.getUnitPrice()),
                entity.getQuantity(),
                Money.format(entity.getLineTotal()),
                delivered);
    }
}
