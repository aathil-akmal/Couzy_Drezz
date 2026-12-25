package com.couzydrezz.catalog.dto;

import java.time.Instant;

public record AdminProductSummaryResponse(
        Long id,
        String name,
        String slug,
        Long categoryId,
        String categoryName,
        String status,
        String basePrice,
        String priceFrom,
        String currency,
        boolean isFeatured,
        long variantCount,
        String primaryImage,
        String primaryImageAlt,
        int version,
        Instant updatedAt) {}
