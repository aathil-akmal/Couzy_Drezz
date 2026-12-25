package com.couzydrezz.catalog.controller;

import com.couzydrezz.catalog.dto.AdminProductDetailResponse;
import com.couzydrezz.catalog.dto.AdminProductSummaryResponse;
import com.couzydrezz.catalog.dto.ImageUpdateRequest;
import com.couzydrezz.catalog.dto.ImageUploadResponse;
import com.couzydrezz.catalog.dto.ProductColorCreateRequest;
import com.couzydrezz.catalog.dto.ProductColorUpdateRequest;
import com.couzydrezz.catalog.dto.ProductCreateRequest;
import com.couzydrezz.catalog.dto.ProductUpdateRequest;
import com.couzydrezz.catalog.dto.VariantCreateRequest;
import com.couzydrezz.catalog.dto.VariantUpdateRequest;
import com.couzydrezz.catalog.service.AdminProductService;
import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Admin product, colour attachment, variant and image management (Section 7.11). */
@RestController
@RequestMapping("/api/v1/admin/products")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin catalogue", description = "Admin category, colour and size management")
public class AdminProductController {

    private final AdminProductService adminProductService;

    public AdminProductController(AdminProductService adminProductService) {
        this.adminProductService = adminProductService;
    }

    @GetMapping
    @Operation(summary = "Paged admin product list with q, status and category filters")
    public PageResponse<AdminProductSummaryResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return adminProductService.list(q, status, categoryId, page, pageSize);
    }

    @PostMapping
    @Operation(summary = "Create a product in DRAFT status")
    public ResponseEntity<AdminProductDetailResponse> create(@Valid @RequestBody ProductCreateRequest request) {
        AdminProductDetailResponse created = adminProductService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/admin/products/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Full admin product view including colours, variants, images and inventory snapshots")
    public AdminProductDetailResponse get(@PathVariable Long id) {
        return adminProductService.get(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update core product fields and status with optimistic locking")
    public AdminProductDetailResponse update(
            @PathVariable Long id, @Valid @RequestBody ProductUpdateRequest request) {
        return adminProductService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a never-published draft with no references")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        adminProductService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/colors")
    @Operation(summary = "Attach a colour to a product")
    public ResponseEntity<AdminProductDetailResponse.AdminProductColorResponse> addColor(
            @PathVariable Long id, @Valid @RequestBody ProductColorCreateRequest request) {
        AdminProductDetailResponse.AdminProductColorResponse created = adminProductService.addColor(id, request);
        return ResponseEntity.created(URI.create("/api/v1/admin/products/" + id + "/colors/" + created.productColorId()))
                .body(created);
    }

    @PutMapping("/{id}/colors/{productColorId}")
    @Operation(summary = "Update a product colour's display order and active flag")
    public AdminProductDetailResponse.AdminProductColorResponse updateColor(
            @PathVariable Long id,
            @PathVariable Long productColorId,
            @Valid @RequestBody ProductColorUpdateRequest request) {
        return adminProductService.updateColor(id, productColorId, request);
    }

    @DeleteMapping("/{id}/colors/{productColorId}")
    @Operation(summary = "Remove a product colour when its variants have no stock movements")
    public ResponseEntity<Void> deleteColor(@PathVariable Long id, @PathVariable Long productColorId) {
        adminProductService.deleteColor(id, productColorId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/variants")
    @Operation(summary = "Create a variant, its inventory row and an optional initial STOCK_IN movement")
    public ResponseEntity<AdminProductDetailResponse.AdminVariantResponse> createVariant(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody VariantCreateRequest request) {
        AdminProductDetailResponse.AdminVariantResponse created =
                adminProductService.createVariant(id, request, principal.userId());
        return ResponseEntity.created(URI.create("/api/v1/admin/products/" + id + "/variants/" + created.variantId()))
                .body(created);
    }

    @PutMapping("/{id}/variants/{variantId}")
    @Operation(summary = "Update a variant's price override and active flag with optimistic locking")
    public AdminProductDetailResponse.AdminVariantResponse updateVariant(
            @PathVariable Long id,
            @PathVariable Long variantId,
            @Valid @RequestBody VariantUpdateRequest request) {
        return adminProductService.updateVariant(id, variantId, request);
    }

    @DeleteMapping("/{id}/variants/{variantId}")
    @Operation(summary = "Delete an unreferenced variant or deactivate one with stock movements")
    public ResponseEntity<Void> deleteVariant(@PathVariable Long id, @PathVariable Long variantId) {
        adminProductService.deleteVariant(id, variantId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a JPEG, PNG or WebP image up to 5 MB; metadata is stripped and the key is generated")
    public ResponseEntity<ImageUploadResponse> uploadImage(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam("altText") String altText,
            @RequestParam(value = "productColorId", required = false) Long productColorId,
            @RequestParam(value = "displayOrder", required = false) Integer displayOrder,
            @RequestParam(value = "isPrimary", required = false) Boolean isPrimary) {
        ImageUploadResponse uploaded =
                adminProductService.uploadImage(id, file, altText, productColorId, displayOrder, isPrimary);
        return ResponseEntity.created(URI.create("/api/v1/admin/products/" + id + "/images/" + uploaded.id()))
                .body(uploaded);
    }

    @PutMapping("/{id}/images/{imageId}")
    @Operation(summary = "Update image alt text, gallery colour, display order and primary flag")
    public ImageUploadResponse updateImage(
            @PathVariable Long id, @PathVariable Long imageId, @Valid @RequestBody ImageUpdateRequest request) {
        return adminProductService.updateImage(id, imageId, request);
    }

    @DeleteMapping("/{id}/images/{imageId}")
    @Operation(summary = "Delete image metadata and its stored object")
    public ResponseEntity<Void> deleteImage(@PathVariable Long id, @PathVariable Long imageId) {
        adminProductService.deleteImage(id, imageId);
        return ResponseEntity.noContent().build();
    }
}
