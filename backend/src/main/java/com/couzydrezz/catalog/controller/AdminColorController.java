package com.couzydrezz.catalog.controller;

import com.couzydrezz.catalog.dto.AdminColorResponse;
import com.couzydrezz.catalog.dto.ColorRequest;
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

/** Admin colour dictionary management (Section 7.10). */
@RestController
@RequestMapping("/api/v1/admin/colors")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin catalogue", description = "Admin category, colour and size management")
public class AdminColorController {

    private final ColorSizeService colorSizeService;

    public AdminColorController(ColorSizeService colorSizeService) {
        this.colorSizeService = colorSizeService;
    }

    @GetMapping
    @Operation(summary = "List all colours including inactive ones")
    public List<AdminColorResponse> list() {
        return colorSizeService.listColors();
    }

    @PostMapping
    @Operation(summary = "Create a colour")
    public ResponseEntity<AdminColorResponse> create(@Valid @RequestBody ColorRequest request) {
        AdminColorResponse created = colorSizeService.createColor(request);
        return ResponseEntity.created(URI.create("/api/v1/admin/colors/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a colour")
    public AdminColorResponse update(@PathVariable Long id, @Valid @RequestBody ColorRequest request) {
        return colorSizeService.updateColor(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an unreferenced colour")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        colorSizeService.deleteColor(id);
        return ResponseEntity.noContent().build();
    }
}
