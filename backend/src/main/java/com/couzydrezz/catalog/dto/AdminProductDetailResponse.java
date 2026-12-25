package com.couzydrezz.catalog.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record AdminProductDetailResponse(
        Long id,
        String name,
        String slug,
        Long categoryId,
        String categoryName,
        String categorySlug,
        String shortDescription,
        String description,
        String basePrice,
        String currency,
        String status,
        boolean isFeatured,
        BigDecimal ratingAverage,
        int reviewCount,
        int version,
        Instant createdAt,
        Instant updatedAt,
        List<AdminImageResponse> images,
        List<AdminProductColorResponse> colors,
        List<AdminVariantResponse> variants) {

    public record AdminProductColorResponse(
            Long productColorId,
            Long colorId,
            String name,
            String slug,
            String hexCode,
            int displayOrder,
            boolean isActive) {}

    public record AdminVariantResponse(
            Long variantId,
            Long productColorId,
            Long sizeId,
            String sizeCode,
            String sizeLabel,
            String sku,
            String priceOverride,
            String effectivePrice,
            boolean isActive,
            int version,
            AdminInventorySnapshot inventory) {}

    public record AdminInventorySnapshot(
            int quantityOnHand,
            int quantityReserved,
            int availableQuantity,
            int lowStockThreshold,
            boolean lowStock,
            int version) {}
}
