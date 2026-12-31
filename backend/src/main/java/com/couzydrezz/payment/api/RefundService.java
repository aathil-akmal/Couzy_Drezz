package com.couzydrezz.payment.api;

import com.couzydrezz.common.api.PageResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Published refund and refund follow-up operations (Sections 7.15, 9.5 and 9.6).
 * Order cancellation joins the caller's transaction through
 * {@link #startRefundForCancelledOrder} and calls
 * {@link #processApiRefund(long)} only after that transaction commits.
 */
public interface RefundService {

    /** Admin-initiated full refund (202 async). Performs the gateway call after the reserve transaction commits. */
    RefundView requestAdminRefund(
            long paymentId,
            String idempotencyKey,
            BigDecimal requestedAmount,
            String reason,
            String note,
            long actorUserId,
            String ipAddress,
            String userAgent,
            String method,
            String path);

    /** Confirms a PROCESSING or MANUAL_PENDING refund after the money has gone back. */
    RefundView confirmRefund(
            long refundId, String note, long actorUserId, String ipAddress, String userAgent);

    /** Withdraws a REQUESTED or MANUAL_PENDING refund and returns the payment to PAID. */
    RefundView cancelRefund(
            long refundId, String note, long actorUserId, String ipAddress, String userAgent);

    /**
     * Reserves a refund for a paid online order that is being cancelled. Joins
     * the caller's transaction (MANDATORY); the caller calls
     * {@link #processApiRefund(long)} after commit when mode is API.
     */
    RefundView startRefundForCancelledOrder(long paymentId, String origin, Long actorUserId, String reason, Instant now);

    /**
     * Calls the gateway for a REQUESTED API refund outside any transaction and
     * applies accepted/rejected/timeout outcomes. Returns the latest view.
     */
    RefundView processApiRefund(long refundId);

    Optional<RefundView> findById(long refundId);

    /** Paged admin refund list with validated filters (Section 7.15). */
    PageResponse<RefundView> listRefunds(
            String status, String mode, Instant from, Instant to, int page, int pageSize);

    List<RefundView> findRefundsForOrder(long orderId);

    List<RefundView> findRefundsForPayment(long paymentId);

    /** API refunds still REQUESTED/PROCESSING, oldest first, bounded by limit. */
    List<RefundView> findFollowUpCandidates(Instant now, int limit);

    /** MANUAL_PENDING refunds older than the cutoff (48 h escalation, Sections 9.8 and 12.5). */
    List<RefundView> findManualEscalationCandidates(Instant now, Instant cutoff, int limit);

    /** Applies a retrieval status to an API refund; completion moves the payment to REFUNDED. */
    RefundView applyGatewayStatus(long refundId, PaymentGateway.PaymentStatus status, Instant now);

    List<Long> findUnrefundedLateSuccessPaymentIds(int limit);

    /** Creates the SYSTEM refund for a marked late-success payment inside the caller's transaction. */
    RefundView startSystemRefundForLateSuccess(long paymentId, Instant now);

    /** Creates a SYSTEM refund for a payment inside the caller's transaction (webhook path). */
    RefundView createSystemRefundInTransaction(long paymentId, String reasonCode, Instant now);
}
