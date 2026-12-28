package com.couzydrezz.cart.dto;

import java.util.List;

/** Server-recalculated cart view (Section 7.5). Money values are decimal strings. */
public record CartResponse(
        List<CartItemResponse> items, String subtotal, String currency, int totalQuantity) {

    public CartResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record CartItemResponse(
            long variantId,
            long productId,
            String productName,
            String productSlug,
            String variantSku,
            String colorName,
            String sizeLabel,
            String imageUrl,
            String unitPrice,
            int quantity,
            String lineTotal,
            String availability,
            int availableQuantity) {}
}
