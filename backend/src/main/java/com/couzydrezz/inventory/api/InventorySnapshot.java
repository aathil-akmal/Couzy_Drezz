package com.couzydrezz.inventory.api;

/** Cross-module inventory view carried by IDs and primitive values only. */
public record InventorySnapshot(
        long variantId,
        int quantityOnHand,
        int quantityReserved,
        int availableQuantity,
        int lowStockThreshold,
        boolean lowStock,
        int version) {}
