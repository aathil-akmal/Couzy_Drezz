package com.couzydrezz.catalog.dto;

public record AdminImageResponse(
        Long id,
        String url,
        String altText,
        Long productColorId,
        int displayOrder,
        boolean isPrimary) {}
