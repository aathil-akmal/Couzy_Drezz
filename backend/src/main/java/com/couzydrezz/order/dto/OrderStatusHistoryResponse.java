package com.couzydrezz.order.dto;

import com.couzydrezz.order.entity.OrderStatusHistoryEntity;
import java.time.Instant;

/** One immutable row of the order status timeline. */
public record OrderStatusHistoryResponse(
        String fromStatus, String toStatus, Long changedByUserId, String note, Instant createdAt) {

    public static OrderStatusHistoryResponse from(OrderStatusHistoryEntity entity) {
        return new OrderStatusHistoryResponse(
                entity.getFromStatus(),
                entity.getToStatus(),
                entity.getChangedByUserId(),
                entity.getNote(),
                entity.getCreatedAt());
    }
}
