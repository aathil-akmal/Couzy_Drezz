package com.couzydrezz.payment.api;

import java.time.Instant;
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

    /** Online PENDING attempts created at or before the cutoff, oldest first (pending-payment sweep). */
    List<PaymentAttemptView> findPendingOlderThan(Instant cutoff, int limit);

    /** Marks the order's PENDING COD payment PAID at cash collection (admin deliver). */
    boolean confirmCodPayment(long orderId, Instant paidAt);

    /** Cancels the order's PENDING COD payment (admin cancel / refused at door). */
    boolean cancelCodPayment(long orderId, Instant now);
}
