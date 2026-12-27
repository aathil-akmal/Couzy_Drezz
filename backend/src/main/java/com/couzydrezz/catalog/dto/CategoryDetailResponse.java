package com.couzydrezz.catalog.dto;

import java.util.List;

public record CategoryDetailResponse(
        Long id,
        String name,
        String slug,
        String description,
        String imageUrl,
        int displayOrder,
        boolean isActive,
        List<CategoryBreadcrumb> breadcrumb,
        List<CategoryTreeNode> children) {}
