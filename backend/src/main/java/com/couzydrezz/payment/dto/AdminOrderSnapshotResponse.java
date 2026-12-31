package com.couzydrezz.payment.dto;

import com.couzydrezz.common.api.Money;
import com.couzydrezz.order.api.OrderAdminSnapshot;
import java.time.Instant;

/** Linked order summary shown on admin payment and refund detail (Section 7.15). */
public record AdminOrderSnapshotResponse(
        long orderId,
        String orderNumber,
        long userId,
        String status,
        String paymentMethod,
        String currency,
        String grandTotal,
        Instant placedAt,
        Instant confirmedAt,
        Instant shippedAt,
        Instant deliveredAt,
        Instant cancelledAt,
        String cancellationReason,
        String customerEmail,
        String customerName) {

    public static AdminOrderSnapshotResponse from(OrderAdminSnapshot snapshot) {
        if (snapshot == null) {
            return null;
        }
        return new AdminOrderSnapshotResponse(
                snapshot.orderId(),
                snapshot.orderNumber(),
                snapshot.userId(),
                snapshot.status(),
                snapshot.paymentMethod(),
                snapshot.currency(),
                Money.format(snapshot.grandTotal()),
                snapshot.placedAt(),
                snapshot.confirmedAt(),
                snapshot.shippedAt(),
                snapshot.deliveredAt(),
                snapshot.cancelledAt(),
                snapshot.cancellationReason(),
                snapshot.customerEmail(),
                snapshot.customerName());
    }
}
