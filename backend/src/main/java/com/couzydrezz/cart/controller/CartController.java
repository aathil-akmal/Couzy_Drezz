package com.couzydrezz.cart.controller;

import com.couzydrezz.cart.dto.AddCartItemRequest;
import com.couzydrezz.cart.dto.CartResponse;
import com.couzydrezz.cart.dto.UpdateCartItemRequest;
import com.couzydrezz.cart.service.CartService;
import com.couzydrezz.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Customer cart endpoints (Section 7.5), always scoped to the authenticated principal. */
@RestController
@RequestMapping("/api/v1/cart")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Cart", description = "Customer cart with server-recalculated pricing and stock")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    @Operation(summary = "View the caller's cart with current prices and stock warnings")
    public CartResponse getCart(@AuthenticationPrincipal AuthenticatedUser principal) {
        return cartService.getCart(principal.userId());
    }

    @PostMapping("/items")
    @Operation(summary = "Add or increment a variant in the cart (max 99)")
    public CartResponse addItem(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody AddCartItemRequest request) {
        return cartService.addItem(principal.userId(), request);
    }

    @PatchMapping("/items/{variantId}")
    @Operation(summary = "Set the quantity of a cart line")
    public CartResponse updateItem(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable long variantId,
            @Valid @RequestBody UpdateCartItemRequest request) {
        return cartService.updateItem(principal.userId(), variantId, request);
    }

    @DeleteMapping("/items/{variantId}")
    @Operation(summary = "Remove a cart line")
    public ResponseEntity<Void> removeItem(
            @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable long variantId) {
        cartService.removeItem(principal.userId(), variantId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    @Operation(summary = "Clear the caller's cart")
    public ResponseEntity<Void> clearCart(@AuthenticationPrincipal AuthenticatedUser principal) {
        cartService.clearCart(principal.userId());
        return ResponseEntity.noContent().build();
    }
}
