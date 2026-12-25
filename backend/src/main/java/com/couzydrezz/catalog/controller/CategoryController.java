package com.couzydrezz.catalog.controller;

import com.couzydrezz.catalog.dto.CategoryDetailResponse;
import com.couzydrezz.catalog.dto.CategoryTreeNode;
import com.couzydrezz.catalog.service.CategoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public category tree and detail (Section 7.4). */
@RestController
@RequestMapping("/api/v1/categories")
@Tag(name = "Catalog", description = "Public category, filter and product catalogue")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    @Operation(summary = "Active category tree for navigation")
    public List<CategoryTreeNode> tree() {
        return categoryService.publicTree();
    }

    @GetMapping("/{slug}")
    @Operation(summary = "Active category detail, breadcrumb and children")
    public CategoryDetailResponse detail(@PathVariable String slug) {
        return categoryService.publicDetail(slug);
    }
}
