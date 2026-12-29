package com.couzydrezz.order.dto;

import java.util.List;

/**
 * Server-priced checkout summary from POST /checkout/preview. Money values are decimal strings.
 * {@code warnings} lists only checkout-blocking issues (unavailable or insufficient-stock lines);
 * LOW_STOCK is informational on each item's availability/availableQuantity.
 */
public record CheckoutPreviewResponse(
        List<PreviewItem> items,
        String subtotal,
        String shippingFee,
        String taxTotal,
        String discountTotal,
        String grandTotal,
        String currency,
        List<String> warnings) {

    public CheckoutPreviewResponse {
        items = items == null ? List.of() : List.copyOf(items);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public record PreviewItem(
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
