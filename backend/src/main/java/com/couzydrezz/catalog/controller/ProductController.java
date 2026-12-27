package com.couzydrezz.catalog.controller;

import com.couzydrezz.catalog.dto.ProductCardResponse;
import com.couzydrezz.catalog.dto.ProductDetailResponse;
import com.couzydrezz.catalog.service.ProductCatalogService;
import com.couzydrezz.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public product listing and detail (Section 7.4). */
@RestController
@RequestMapping("/api/v1/products")
@Tag(name = "Catalog", description = "Public category, filter and product catalogue")
public class ProductController {

    private final ProductCatalogService productCatalogService;

    public ProductController(ProductCatalogService productCatalogService) {
        this.productCatalogService = productCatalogService;
    }

    @GetMapping
    @Operation(summary = "Paginated product cards with catalog filters and sorting")
    public PageResponse<ProductCardResponse> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String color,
            @RequestParam(required = false) String size,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return productCatalogService.listProducts(
                category, q, color, size, minPrice, maxPrice, sort, page, pageSize);
    }

    @GetMapping("/{slug}")
    @Operation(summary = "Full public product detail with colours, galleries, variants and availability")
    public ProductDetailResponse detail(@PathVariable String slug) {
        return productCatalogService.productDetail(slug);
    }
}
