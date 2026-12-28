package com.couzydrezz.order.controller;

import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.order.dto.AdminOrderDetailResponse;
import com.couzydrezz.order.dto.AdminOrderSummaryResponse;
import com.couzydrezz.order.service.AdminOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only admin order queue and detail (Section 7.14). Shipping, delivery
 * and administrative cancellation are Phase 4 carry-overs.
 */
@RestController
@RequestMapping("/api/v1/admin/orders")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin orders", description = "Read-only admin order queue and detail")
public class AdminOrderController {

    private final AdminOrderService adminOrderService;

    public AdminOrderController(AdminOrderService adminOrderService) {
        this.adminOrderService = adminOrderService;
    }

    @GetMapping
    @Operation(summary = "Paged order queue (defaults to PROCESSING, oldest first)")
    public PageResponse<AdminOrderSummaryResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return adminOrderService.list(status, paymentMethod, from, to, q, sort, page, pageSize);
    }

    @GetMapping("/{orderNumber}")
    @Operation(summary = "Full order detail with customer, items, addresses, payments, history and stock movements")
    public AdminOrderDetailResponse detail(@PathVariable String orderNumber) {
        return adminOrderService.detail(orderNumber);
    }
}
