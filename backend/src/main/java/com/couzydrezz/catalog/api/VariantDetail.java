package com.couzydrezz.catalog.api;

import java.math.BigDecimal;

/**
 * Published catalog snapshot used by cart and order pricing. The effective
 * price is already resolved from {@code price_override} or the product base
 * price; callers never compute it themselves.
 */
public record VariantDetail(
        long variantId,
        long productId,
        String productName,
        String productSlug,
        String variantSku,
        String colorName,
        String sizeLabel,
        String imageUrl,
        BigDecimal unitPrice,
        String currency,
        boolean variantActive,
        boolean productColorActive,
        boolean sizeActive,
        boolean productActive) {

    public boolean sellable() {
        return variantActive && productColorActive && sizeActive && productActive;
    }
}
