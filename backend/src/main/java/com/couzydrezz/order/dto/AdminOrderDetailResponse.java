package com.couzydrezz.order.dto;

import com.couzydrezz.payment.api.PaymentSummaryResponse;
import com.couzydrezz.payment.api.RefundSummaryResponse;
import java.time.Instant;
import java.util.List;

/** Read-only admin order detail: customer, items, addresses, payments, history and stock movements. */
public record AdminOrderDetailResponse(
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
        CustomerSummaryResponse customer,
        OrderAddressResponse shippingAddress,
        OrderAddressResponse billingAddress,
        List<OrderItemResponse> items,
        List<PaymentSummaryResponse> payments,
        List<RefundSummaryResponse> refunds,
        List<OrderStatusHistoryResponse> statusHistory,
        List<StockMovementResponse> stockMovements) {

    public AdminOrderDetailResponse {
        items = items == null ? List.of() : List.copyOf(items);
        payments = payments == null ? List.of() : List.copyOf(payments);
        refunds = refunds == null ? List.of() : List.copyOf(refunds);
        statusHistory = statusHistory == null ? List.of() : List.copyOf(statusHistory);
        stockMovements = stockMovements == null ? List.of() : List.copyOf(stockMovements);
    }
}
