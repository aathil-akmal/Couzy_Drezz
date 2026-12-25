package com.couzydrezz.catalog.controller;

import com.couzydrezz.catalog.dto.AdminSizeResponse;
import com.couzydrezz.catalog.dto.SizeRequest;
import com.couzydrezz.catalog.dto.SizeUpdateRequest;
import com.couzydrezz.catalog.service.ColorSizeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin size dictionary management (Section 7.10). */
@RestController
@RequestMapping("/api/v1/admin/sizes")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin catalogue", description = "Admin category, colour and size management")
public class AdminSizeController {

    private final ColorSizeService colorSizeService;

    public AdminSizeController(ColorSizeService colorSizeService) {
        this.colorSizeService = colorSizeService;
    }

    @GetMapping
    @Operation(summary = "List all sizes including inactive ones")
    public List<AdminSizeResponse> list() {
        return colorSizeService.listSizes();
    }

    @PostMapping
    @Operation(summary = "Create a size")
    public ResponseEntity<AdminSizeResponse> create(@Valid @RequestBody SizeRequest request) {
        AdminSizeResponse created = colorSizeService.createSize(request);
        return ResponseEntity.created(URI.create("/api/v1/admin/sizes/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a size label, order and active flag")
    public AdminSizeResponse update(@PathVariable Long id, @Valid @RequestBody SizeUpdateRequest request) {
        return colorSizeService.updateSize(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an unreferenced size")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        colorSizeService.deleteSize(id);
        return ResponseEntity.noContent().build();
    }
}
