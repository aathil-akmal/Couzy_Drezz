package com.couzydrezz.catalog.dto;

import java.math.BigDecimal;
import java.util.List;

public record ProductDetailResponse(
        Long id,
        String name,
        String slug,
        String shortDescription,
        String description,
        String basePrice,
        String currency,
        CategorySummary category,
        BigDecimal ratingAverage,
        int reviewCount,
        boolean isFeatured,
        List<ProductImageResponse> images,
        List<ProductColorOption> colors) {

    public record CategorySummary(Long id, String name, String slug) {}

    public record ProductImageResponse(
            Long id,
            String url,
            String altText,
            Long productColorId,
            int displayOrder,
            boolean isPrimary) {}

    public record ProductColorOption(
            Long productColorId,
            Long colorId,
            String name,
            String slug,
            String hexCode,
            List<Long> galleryImageIds,
            List<ProductSizeOption> sizes) {}

    public record ProductSizeOption(
            Long sizeId,
            String code,
            String label,
            Long variantId,
            String sku,
            String price,
            int availableQuantity,
            boolean inStock,
            int lowStockThreshold,
            boolean lowStock) {}
}
