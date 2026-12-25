package com.couzydrezz.catalog.dto;

import java.util.List;

public record CategoryTreeNode(
        Long id,
        String name,
        String slug,
        String description,
        String imageUrl,
        int displayOrder,
        boolean isActive,
        List<CategoryTreeNode> children) {}
