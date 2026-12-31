package com.couzydrezz.order.controller;

import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.order.dto.AdminCancelOrderRequest;
import com.couzydrezz.order.dto.AdminOrderDetailResponse;
import com.couzydrezz.order.dto.AdminOrderSummaryResponse;
import com.couzydrezz.order.dto.DeliverOrderRequest;
import com.couzydrezz.order.dto.ShipOrderRequest;
import com.couzydrezz.order.service.AdminOrderService;
import com.couzydrezz.security.AuthenticatedUser;
import com.couzydrezz.security.RequestInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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

/** Admin order queue, detail, ship, deliver and cancel (Section 7.14). */
@RestController
@RequestMapping("/api/v1/admin/orders")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin orders", description = "Admin order queue, detail, shipment, delivery and cancellation")
public class AdminOrderController {

    private final AdminOrderService adminOrderService;
    private final RequestInfo requestInfo;

    public AdminOrderController(AdminOrderService adminOrderService, RequestInfo requestInfo) {
        this.adminOrderService = adminOrderService;
        this.requestInfo = requestInfo;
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

    @PostMapping("/{orderNumber}/ship")
    @Operation(summary = "Ship a PROCESSING order: converts reservations to SALE movements")
    public AdminOrderDetailResponse ship(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String orderNumber,
            @Valid @RequestBody ShipOrderRequest request,
            HttpServletRequest httpRequest) {
        return adminOrderService.ship(
                orderNumber,
                request,
                principal.userId(),
                requestInfo.ip(httpRequest),
                RequestInfo.userAgent(httpRequest));
    }

    @PostMapping("/{orderNumber}/deliver")
    @Operation(summary = "Deliver a SHIPPED order; COD requires codCollected=true")
    public AdminOrderDetailResponse deliver(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String orderNumber,
            @Valid @RequestBody(required = false) DeliverOrderRequest request,
            HttpServletRequest httpRequest) {
        return adminOrderService.deliver(
                orderNumber,
                request,
                principal.userId(),
                requestInfo.ip(httpRequest),
                RequestInfo.userAgent(httpRequest));
    }

    @PostMapping("/{orderNumber}/cancel")
    @Operation(summary = "Cancel an order before shipment (or record a refused COD parcel); starts a refund when paid online")
    public AdminOrderDetailResponse cancel(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String orderNumber,
            @Valid @RequestBody AdminCancelOrderRequest request,
            HttpServletRequest httpRequest) {
        return adminOrderService.cancel(
                orderNumber,
                request,
                principal.userId(),
                requestInfo.ip(httpRequest),
                RequestInfo.userAgent(httpRequest));
    }
}
