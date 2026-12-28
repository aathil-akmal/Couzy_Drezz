package com.couzydrezz.order.controller;

import com.couzydrezz.order.dto.CheckoutPreviewRequest;
import com.couzydrezz.order.dto.CheckoutPreviewResponse;
import com.couzydrezz.order.service.OrderService;
import com.couzydrezz.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Server-priced checkout preview (Section 7.6). */
@RestController
@RequestMapping("/api/v1/checkout")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Checkout", description = "Server-priced checkout preview")
public class CheckoutController {

    private final OrderService orderService;

    public CheckoutController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/preview")
    @Operation(summary = "Preview checkout totals with configured flat shipping and zero tax")
    public CheckoutPreviewResponse preview(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CheckoutPreviewRequest request) {
        return orderService.preview(principal.userId(), request);
    }
}
