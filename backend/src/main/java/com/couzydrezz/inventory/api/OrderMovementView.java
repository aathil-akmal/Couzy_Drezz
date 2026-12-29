package com.couzydrezz.inventory.api;

import java.time.Instant;

/** Append-only stock movement attached to an order, shown in admin order detail. */
public record OrderMovementView(
        long id,
        long variantId,
        long orderId,
        String type,
        int onHandDelta,
        int reservedDelta,
        String reason,
        Long actorUserId,
        Instant createdAt) {}
