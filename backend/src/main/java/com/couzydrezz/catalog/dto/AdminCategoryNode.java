package com.couzydrezz.catalog.dto;

import java.util.List;

public record AdminCategoryNode(
        Long id,
        Long parentId,
        String name,
        String slug,
        String description,
        String imageKey,
        String imageUrl,
        int displayOrder,
        boolean isActive,
        List<AdminCategoryNode> children) {}
