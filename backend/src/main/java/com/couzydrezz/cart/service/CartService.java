package com.couzydrezz.cart.service;

import com.couzydrezz.cart.api.CartCheckoutPort;
import com.couzydrezz.cart.api.CartLine;
import com.couzydrezz.cart.dto.AddCartItemRequest;
import com.couzydrezz.cart.dto.CartResponse;
import com.couzydrezz.cart.dto.CartResponse.CartItemResponse;
import com.couzydrezz.cart.dto.UpdateCartItemRequest;
import com.couzydrezz.cart.entity.CartEntity;
import com.couzydrezz.cart.entity.CartItemEntity;
import com.couzydrezz.cart.repository.CartItemRepository;
import com.couzydrezz.cart.repository.CartRepository;
import com.couzydrezz.catalog.api.CatalogVariantLookup;
import com.couzydrezz.catalog.api.VariantDetail;
import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.api.Money;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.config.OrderProperties;
import com.couzydrezz.inventory.api.InventoryService;
import com.couzydrezz.inventory.api.InventorySnapshot;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Server-priced cart (Sections 4.5, 6.4, 7.5 and 10.3). Prices, images and
 * availability are recalculated from catalog and inventory on every read;
 * clients only send variant IDs and quantities.
 */
@Service
public class CartService implements CartCheckoutPort {

    public static final String AVAILABILITY_OK = "OK";
    public static final String AVAILABILITY_LOW_STOCK = "LOW_STOCK";
    public static final String AVAILABILITY_INSUFFICIENT_STOCK = "INSUFFICIENT_STOCK";
    public static final String AVAILABILITY_UNAVAILABLE = "UNAVAILABLE";

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final CatalogVariantLookup catalogVariantLookup;
    private final InventoryService inventoryService;
    private final OrderProperties orderProperties;
    private final Clock clock;

    public CartService(
            CartRepository cartRepository,
            CartItemRepository cartItemRepository,
            CatalogVariantLookup catalogVariantLookup,
            InventoryService inventoryService,
            OrderProperties orderProperties,
            Clock clock) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.catalogVariantLookup = catalogVariantLookup;
        this.inventoryService = inventoryService;
        this.orderProperties = orderProperties;
        this.clock = clock;
    }

    @Transactional
    public CartResponse getCart(long userId) {
        CartEntity cart = getOrCreateCart(userId);
        return buildResponse(userId, cart);
    }

    @Transactional
    public CartResponse addItem(long userId, AddCartItemRequest request) {
        int requested = request.quantity();
        VariantDetail detail = catalogVariantLookup
                .findVariantDetails(List.of(request.variantId()))
                .get(request.variantId());
        if (detail == null) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found", "The variant does not exist.");
        }
        if (!detail.sellable()) {
            throw insufficientStock(detail, 0, requested);
        }
        Instant now = clock.instant();
        CartEntity cart = getOrCreateCartForUpdate(userId);
        CartItemEntity item = cartItemRepository
                .findByCartIdAndVariantId(cart.getId(), request.variantId())
                .orElse(null);
        int existing = item == null ? 0 : item.getQuantity();
        int newQuantity = existing + requested;
        if (newQuantity > 99) {
            throw validation("quantity", "Quantity must be between 1 and 99.");
        }
        int available = availableQuantity(request.variantId());
        if (available < newQuantity) {
            throw insufficientStock(detail, available, newQuantity);
        }
        if (item == null) {
            item = new CartItemEntity(cart.getId(), request.variantId(), newQuantity, now);
        } else {
            item.setQuantity(newQuantity);
            item.touch(now);
        }
        cartItemRepository.saveAndFlush(item);
        cart.touch(now);
        cartRepository.saveAndFlush(cart);
        return buildResponse(userId, cart);
    }

    @Transactional
    public CartResponse updateItem(long userId, long variantId, UpdateCartItemRequest request) {
        CartEntity cart = cartRepository
                .findByUserIdForUpdate(userId)
                .orElseThrow(() -> resourceNotFound("The cart item does not exist."));
        CartItemEntity item = cartItemRepository
                .findByCartIdAndVariantId(cart.getId(), variantId)
                .orElseThrow(() -> resourceNotFound("The cart item does not exist."));
        int quantity = request.quantity();
        VariantDetail detail = catalogVariantLookup.findVariantDetails(List.of(variantId)).get(variantId);
        if (detail == null || !detail.sellable()) {
            throw insufficientStock(detail, 0, quantity);
        }
        int available = availableQuantity(variantId);
        if (available < quantity) {
            throw insufficientStock(detail, available, quantity);
        }
        Instant now = clock.instant();
        item.setQuantity(quantity);
        item.touch(now);
        cartItemRepository.saveAndFlush(item);
        cart.touch(now);
        cartRepository.saveAndFlush(cart);
        return buildResponse(userId, cart);
    }

    @Transactional
    public void removeItem(long userId, long variantId) {
        CartEntity cart = cartRepository
                .findByUserIdForUpdate(userId)
                .orElseThrow(() -> resourceNotFound("The cart item does not exist."));
        CartItemEntity item = cartItemRepository
                .findByCartIdAndVariantId(cart.getId(), variantId)
                .orElseThrow(() -> resourceNotFound("The cart item does not exist."));
        cartItemRepository.delete(item);
        cartItemRepository.flush();
        cart.touch(clock.instant());
        cartRepository.save(cart);
    }

    @Transactional
    public void clearCart(long userId) {
        clear(userId);
    }

    @Override
    @Transactional
    public List<CartLine> findLines(long userId) {
        return cartRepository
                .findByUserId(userId)
                .map(cart -> cartItemRepository.findByCartIdOrderByIdAsc(cart.getId()).stream()
                        .map(item -> new CartLine(item.getVariantId(), item.getQuantity()))
                        .toList())
                .orElse(List.of());
    }

    @Override
    @Transactional
    public void clear(long userId) {
        cartRepository.findByUserIdForUpdate(userId).ifPresent(cart -> {
            cartItemRepository.deleteByCartId(cart.getId());
            cartItemRepository.flush();
            cart.touch(clock.instant());
            cartRepository.save(cart);
        });
    }

    private CartEntity getOrCreateCart(long userId) {
        return cartRepository.findByUserId(userId).orElseGet(() -> {
            Instant now = clock.instant();
            return cartRepository.saveAndFlush(new CartEntity(userId, now));
        });
    }

    private CartEntity getOrCreateCartForUpdate(long userId) {
        return cartRepository.findByUserIdForUpdate(userId).orElseGet(() -> {
            Instant now = clock.instant();
            return cartRepository.saveAndFlush(new CartEntity(userId, now));
        });
    }

    private CartResponse buildResponse(long userId, CartEntity cart) {
        List<CartItemEntity> items = cartItemRepository.findByCartIdOrderByIdAsc(cart.getId());
        if (items.isEmpty()) {
            return new CartResponse(List.of(), Money.format(BigDecimal.ZERO), orderProperties.currency(), 0);
        }
        List<Long> variantIds = items.stream().map(CartItemEntity::getVariantId).toList();
        Map<Long, VariantDetail> details = catalogVariantLookup.findVariantDetails(variantIds);
        Map<Long, InventorySnapshot> snapshots = inventoryService.findSnapshots(variantIds);
        List<CartItemResponse> responses = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        int totalQuantity = 0;
        for (CartItemEntity item : items) {
            VariantDetail detail = details.get(item.getVariantId());
            InventorySnapshot snapshot = snapshots.get(item.getVariantId());
            int available = snapshot == null ? 0 : snapshot.availableQuantity();
            int threshold = snapshot == null ? 0 : snapshot.lowStockThreshold();
            String availability;
            if (detail == null || !detail.sellable()) {
                availability = AVAILABILITY_UNAVAILABLE;
                available = 0;
            } else if (item.getQuantity() > available) {
                availability = AVAILABILITY_INSUFFICIENT_STOCK;
            } else if (available <= threshold) {
                availability = AVAILABILITY_LOW_STOCK;
            } else {
                availability = AVAILABILITY_OK;
            }
            BigDecimal unitPrice = detail == null ? BigDecimal.ZERO : detail.unitPrice();
            BigDecimal lineTotal = unitPrice
                    .multiply(BigDecimal.valueOf(item.getQuantity()))
                    .setScale(2, RoundingMode.HALF_UP);
            subtotal = subtotal.add(lineTotal);
            totalQuantity += item.getQuantity();
            responses.add(new CartItemResponse(
                    item.getVariantId(),
                    detail == null ? 0L : detail.productId(),
                    detail == null ? "Unavailable product" : detail.productName(),
                    detail == null ? "" : detail.productSlug(),
                    detail == null ? "" : detail.variantSku(),
                    detail == null ? "" : detail.colorName(),
                    detail == null ? "" : detail.sizeLabel(),
                    detail == null ? null : detail.imageUrl(),
                    Money.format(unitPrice),
                    item.getQuantity(),
                    Money.format(lineTotal),
                    availability,
                    available));
        }
        return new CartResponse(responses, Money.format(subtotal), orderProperties.currency(), totalQuantity);
    }

    private int availableQuantity(long variantId) {
        return inventoryService
                .findSnapshots(List.of(variantId))
                .values()
                .stream()
                .findFirst()
                .map(InventorySnapshot::availableQuantity)
                .orElse(0);
    }

    private static ApiException insufficientStock(VariantDetail detail, int available, int requested) {
        String name = detail == null
                ? "this variant"
                : detail.productName() + " (" + detail.colorName() + " / " + detail.sizeLabel() + ")";
        int safeAvailable = Math.max(available, 0);
        return new ApiException(
                HttpStatus.CONFLICT,
                "INSUFFICIENT_STOCK",
                "Insufficient stock",
                "Only " + safeAvailable + " units of " + name + " are available.",
                List.of(new FieldViolation("quantity", "Must be between 1 and " + safeAvailable + ".")));
    }

    private static ApiException validation(String field, String message) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more fields are invalid.",
                List.of(new FieldViolation(field, message)));
    }

    private static ApiException resourceNotFound(String detail) {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found", detail);
    }
}
