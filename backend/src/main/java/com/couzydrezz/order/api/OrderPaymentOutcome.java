package com.couzydrezz.order.api;

/** Result of applying a gateway payment outcome to an order. */
public enum OrderPaymentOutcome {
    /** The order moved to its next state and a history row was appended. */
    TRANSITIONED,
    /** Success arrived for an already cancelled/expired order: keep it cancelled, flag refund. */
    LATE_SUCCESS_ORDER_CANCELLED,
    /** The order was already in a state that ignores this outcome. */
    UNCHANGED
}
