package com.couzydrezz.inventory.dto;

import java.time.Instant;

public record InventoryViewResponse(
        long variantId,
        Long productId,
        String productName,
        String productSlug,
        String sku,
        String colorName,
        String sizeLabel,
        int quantityOnHand,
        int quantityReserved,
        int availableQuantity,
        int lowStockThreshold,
        boolean lowStock,
        int version,
        Instant updatedAt) {}
