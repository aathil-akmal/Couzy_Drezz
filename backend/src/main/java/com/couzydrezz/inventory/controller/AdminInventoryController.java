package com.couzydrezz.inventory.controller;

import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.inventory.dto.InventoryAdjustmentRequest;
import com.couzydrezz.inventory.dto.InventoryMovementResponse;
import com.couzydrezz.inventory.dto.InventoryViewResponse;
import com.couzydrezz.inventory.service.InventoryServiceImpl;
import com.couzydrezz.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin inventory stock view, adjustments and ledger (Section 7.12). */
@RestController
@RequestMapping("/api/v1/admin/inventory")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin inventory", description = "Admin stock levels, adjustments and movement ledger")
public class AdminInventoryController {

    private final InventoryServiceImpl inventoryService;

    public AdminInventoryController(InventoryServiceImpl inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    @Operation(summary = "Paged stock view with q and lowStock filters")
    public PageResponse<InventoryViewResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean lowStock,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return inventoryService.listInventory(q, lowStock, page, pageSize);
    }

    @PostMapping("/adjustments")
    @Operation(summary = "Apply a STOCK_IN or ADJUSTMENT movement and update stock atomically")
    public InventoryViewResponse adjust(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody InventoryAdjustmentRequest request) {
        return inventoryService.adjust(request, principal.userId());
    }

    @GetMapping("/{variantId}/movements")
    @Operation(summary = "Paged append-only stock ledger for a variant")
    public PageResponse<InventoryMovementResponse> movements(
            @PathVariable long variantId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return inventoryService.listMovements(variantId, page, pageSize);
    }
}
