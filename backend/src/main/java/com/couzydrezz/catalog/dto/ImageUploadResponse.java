package com.couzydrezz.catalog.dto;

public record ImageUploadResponse(
        Long id,
        String url,
        String altText,
        Long productColorId,
        int displayOrder,
        boolean isPrimary) {}
