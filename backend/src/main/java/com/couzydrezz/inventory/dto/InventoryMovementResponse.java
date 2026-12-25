package com.couzydrezz.inventory.dto;

import java.time.Instant;

public record InventoryMovementResponse(
        long id,
        long variantId,
        Long orderId,
        String type,
        int onHandDelta,
        int reservedDelta,
        String reason,
        Long actorUserId,
        Instant createdAt) {}
