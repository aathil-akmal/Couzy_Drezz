package com.couzydrezz.order.api;

import java.time.Instant;
import java.util.Optional;

/**
 * Order operations used by the payment module when handling gateway
 * notifications. Keeping this port in {@code order.api} lets the payment
 * module stay independent of order internals and avoids a bean cycle.
 */
public interface OrderPaymentPort {

    /** Locks the order row for payment-event processing; empty when the order number is unknown. */
    Optional<OrderPaymentContext> lockOrderForPayment(String orderNumber);

    /** Read-only lookup used by the fake gateway simulator to verify ownership. */
    Optional<OrderPaymentContext> findOrderPaymentContext(long orderId);

    /** Applies a verified payment success to a locked order. */
    OrderPaymentOutcome recordPaymentSuccess(long orderId, Instant paidAt);

    /** Applies a verified gateway cancellation to a locked order, releasing reservation stock. */
    OrderPaymentOutcome recordPaymentCancelledByGateway(long orderId, Instant occurredAt);
}
