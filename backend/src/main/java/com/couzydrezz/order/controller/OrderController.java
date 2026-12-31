package com.couzydrezz.order.controller;

import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.order.dto.CancelOrderRequest;
import com.couzydrezz.order.dto.OrderResponse;
import com.couzydrezz.order.dto.OrderSummaryResponse;
import com.couzydrezz.order.dto.PaymentRetryResponse;
import com.couzydrezz.order.dto.PlaceOrderRequest;
import com.couzydrezz.order.service.OrderService;
import com.couzydrezz.security.AuthenticatedUser;
import com.couzydrezz.security.RequestInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Customer checkout/order endpoints scoped to the authenticated principal (Section 7.6). */
@RestController
@RequestMapping("/api/v1/account/orders")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Orders", description = "Place orders, view history and detail, retry payment and cancel")
public class OrderController {

    private final OrderService orderService;
    private final RequestInfo requestInfo;

    public OrderController(OrderService orderService, RequestInfo requestInfo) {
        this.orderService = orderService;
        this.requestInfo = requestInfo;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Place an order from the caller's cart with an Idempotency-Key header")
    public OrderResponse placeOrder(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody PlaceOrderRequest request,
            HttpServletRequest httpRequest) {
        return orderService.placeOrder(
                principal.userId(),
                request,
                idempotencyKey,
                httpRequest.getMethod(),
                httpRequest.getRequestURI());
    }

    @GetMapping
    @Operation(summary = "Paged history of the caller's own orders")
    public PageResponse<OrderSummaryResponse> listOrders(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return orderService.listCustomerOrders(principal.userId(), status, page, pageSize);
    }

    @GetMapping("/{orderNumber}")
    @Operation(summary = "Detail for one of the caller's own orders")
    public OrderResponse getOrder(
            @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String orderNumber) {
        return orderService.getCustomerOrder(principal.userId(), orderNumber);
    }

    @PostMapping("/{orderNumber}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Retry online payment while the reservation hold is still active")
    public PaymentRetryResponse retryPayment(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String orderNumber,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            HttpServletRequest httpRequest) {
        return orderService.retryPayment(
                principal.userId(),
                orderNumber,
                idempotencyKey,
                httpRequest.getMethod(),
                httpRequest.getRequestURI());
    }

    @PostMapping("/{orderNumber}/cancel")
    @Operation(summary = "Cancel an AWAITING_PAYMENT or PROCESSING order before shipment; paid online orders start a refund")
    public OrderResponse cancelOrder(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String orderNumber,
            @Valid @RequestBody(required = false) CancelOrderRequest request,
            HttpServletRequest httpRequest) {
        return orderService.cancelOrder(
                principal.userId(),
                orderNumber,
                request,
                requestInfo.ip(httpRequest),
                RequestInfo.userAgent(httpRequest));
    }
}
