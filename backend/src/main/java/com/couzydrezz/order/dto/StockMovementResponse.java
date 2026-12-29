package com.couzydrezz.order.dto;

import com.couzydrezz.inventory.api.OrderMovementView;
import java.time.Instant;

/** Stock movement attached to an order, shown in admin order detail (Section 7.14). */
public record StockMovementResponse(
        long id,
        long variantId,
        String type,
        int onHandDelta,
        int reservedDelta,
        String reason,
        Long actorUserId,
        Instant createdAt) {

    public static StockMovementResponse from(OrderMovementView view) {
        return new StockMovementResponse(
                view.id(),
                view.variantId(),
                view.type(),
                view.onHandDelta(),
                view.reservedDelta(),
                view.reason(),
                view.actorUserId(),
                view.createdAt());
    }
}
