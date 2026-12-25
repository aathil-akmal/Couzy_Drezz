package com.couzydrezz.catalog.dto;

import java.math.BigDecimal;
import java.util.List;

public record ProductCardResponse(
        Long id,
        String name,
        String slug,
        String basePrice,
        String currency,
        String priceFrom,
        String primaryImage,
        String primaryImageAlt,
        String hoverImage,
        String hoverImageAlt,
        List<ProductColorSwatch> colors,
        BigDecimal ratingAverage,
        int reviewCount,
        boolean inStock,
        boolean isFeatured) {

    public record ProductColorSwatch(Long colorId, String name, String slug, String hexCode) {}
}
