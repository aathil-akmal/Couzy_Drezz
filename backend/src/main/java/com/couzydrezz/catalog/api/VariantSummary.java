package com.couzydrezz.catalog.api;

/** Cross-module variant summary (IDs and labels only). */
public record VariantSummary(
        long variantId,
        long productId,
        String productName,
        String productSlug,
        String sku,
        String colorName,
        String sizeLabel,
        boolean active) {}
