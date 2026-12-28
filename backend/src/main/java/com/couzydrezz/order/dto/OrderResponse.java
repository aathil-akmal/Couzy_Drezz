package com.couzydrezz.order.dto;

import com.couzydrezz.payment.api.PaymentSummaryResponse;
import java.time.Instant;
import java.util.List;

/** Customer order detail and placement response (Section 7.6). */
public record OrderResponse(
        String orderNumber,
        String status,
        String paymentMethod,
        String currency,
        String subtotal,
        String shippingFee,
        String taxTotal,
        String discountTotal,
        String grandTotal,
        Instant placedAt,
        Instant confirmedAt,
        Instant shippedAt,
        Instant deliveredAt,
        Instant cancelledAt,
        String cancellationReason,
        Instant stockReservedUntil,
        String carrier,
        String trackingNumber,
        String trackingUrl,
        OrderAddressResponse shippingAddress,
        OrderAddressResponse billingAddress,
        List<OrderItemResponse> items,
        List<OrderStatusHistoryResponse> statusHistory,
        PaymentSummaryResponse payment) {

    public OrderResponse {
        items = items == null ? List.of() : List.copyOf(items);
        statusHistory = statusHistory == null ? List.of() : List.copyOf(statusHistory);
    }
}
