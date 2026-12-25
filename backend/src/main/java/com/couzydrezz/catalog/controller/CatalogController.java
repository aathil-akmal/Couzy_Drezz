package com.couzydrezz.catalog.controller;

import com.couzydrezz.catalog.dto.CatalogFiltersResponse;
import com.couzydrezz.catalog.service.ProductCatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public shop filter values (Section 7.4). */
@RestController
@RequestMapping("/api/v1/catalog")
@Tag(name = "Catalog", description = "Public category, filter and product catalogue")
public class CatalogController {

    private final ProductCatalogService productCatalogService;

    public CatalogController(ProductCatalogService productCatalogService) {
        this.productCatalogService = productCatalogService;
    }

    @GetMapping("/filters")
    @Operation(summary = "Active colours and sizes for shop filters")
    public CatalogFiltersResponse filters() {
        return productCatalogService.filters();
    }
}
