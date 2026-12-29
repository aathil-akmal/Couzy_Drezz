package com.couzydrezz.payment.api;

import java.util.List;
import java.util.Optional;

/**
 * Published payment-attempt operations. Other modules call this port; payment
 * tables are never accessed directly outside the payment module.
 */
public interface PaymentService {

    PaymentAttemptView createAttempt(PaymentAttemptCommand command);

    Optional<PaymentAttemptView> findByIdempotencyKey(String idempotencyKey);

    Optional<PaymentAttemptView> findById(long paymentId);

    Optional<PaymentAttemptView> findLatestByOrderId(long orderId);

    List<PaymentAttemptView> findByOrderId(long orderId);

    void updateRedirectUrl(long paymentId, String redirectUrl);

    /** Cancels every PENDING attempt for the order; returns how many changed. */
    int cancelPendingAttempts(long orderId);
}
