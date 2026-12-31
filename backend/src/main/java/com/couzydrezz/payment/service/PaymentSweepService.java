package com.couzydrezz.payment.service;

import com.couzydrezz.auth.api.AuditRecorder;
import com.couzydrezz.common.api.IdempotencyHasher;
import com.couzydrezz.order.api.OrderPaymentOutcome;
import com.couzydrezz.order.api.OrderPaymentPort;
import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.api.PaymentSweepOutcome;
import com.couzydrezz.payment.api.PaymentSweepPort;
import com.couzydrezz.payment.api.RefundService;
import com.couzydrezz.payment.api.RefundView;
import com.couzydrezz.payment.entity.PaymentEntity;
import com.couzydrezz.payment.entity.PaymentEventEntity;
import com.couzydrezz.payment.repository.PaymentEventRepository;
import com.couzydrezz.payment.repository.PaymentRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies a retrieval (fetchStatus) result through the same state guards as
 * webhook processing, without trusting the client (Section 9.5).
 */
@Service
public class PaymentSweepService implements PaymentSweepPort {

    private static final String RESULT_LATE_SUCCESS = "LATE_SUCCESS_REFUND_REQUIRED";

    private final PaymentRepository paymentRepository;
    private final PaymentEventRepository eventRepository;
    private final PaymentStateMachine stateMachine;
    private final OrderPaymentPort orderPaymentPort;
    private final RefundService refundService;
    private final AuditRecorder auditRecorder;

    public PaymentSweepService(
            PaymentRepository paymentRepository,
            PaymentEventRepository eventRepository,
            PaymentStateMachine stateMachine,
            OrderPaymentPort orderPaymentPort,
            RefundService refundService,
            AuditRecorder auditRecorder) {
        this.paymentRepository = paymentRepository;
        this.eventRepository = eventRepository;
        this.stateMachine = stateMachine;
        this.orderPaymentPort = orderPaymentPort;
        this.refundService = refundService;
        this.auditRecorder = auditRecorder;
    }

    @Override
    @Transactional
    public PaymentSweepOutcome applyRetrievedStatus(
            long paymentId, PaymentGateway.PaymentStatus status, Instant now) {
        PaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId).orElse(null);
        if (payment == null) {
            return PaymentSweepOutcome.unchanged();
        }
        String neutral = status == null || status.status() == null
                ? "UNKNOWN"
                : status.status().trim().toUpperCase(Locale.ROOT);
        String providerStatus = status == null ? null : status.providerStatus();
        switch (neutral) {
            case "PAID" -> {
                if (PaymentEntity.STATUS_PENDING.equals(payment.getStatus())) {
                    stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_PAID);
                    payment.markPaid(now);
                    paymentRepository.saveAndFlush(payment);
                    OrderPaymentOutcome outcome = orderPaymentPort.recordPaymentSuccess(payment.getOrderId(), now);
                    if (outcome == OrderPaymentOutcome.LATE_SUCCESS_ORDER_CANCELLED) {
                        recordRetrievalEvent(payment, neutral, providerStatus, RESULT_LATE_SUCCESS, now);
                        RefundView refund = refundService.createSystemRefundInTransaction(payment.getId(), "LATE_SUCCESS", now);
                        return new PaymentSweepOutcome(RESULT_LATE_SUCCESS, true, refund.id());
                    }
                    recordRetrievalEvent(payment, neutral, providerStatus, "RETRIEVAL_PAID", now);
                    return new PaymentSweepOutcome("RETRIEVAL_PAID", true, null);
                }
                return PaymentSweepOutcome.unchanged();
            }
            case "FAILED" -> {
                if (PaymentEntity.STATUS_PENDING.equals(payment.getStatus())) {
                    stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_FAILED);
                    payment.markFailed(
                            "RETRIEVAL_DECLINED",
                            "Payment failed according to gateway retrieval.",
                            now);
                    paymentRepository.saveAndFlush(payment);
                    recordRetrievalEvent(payment, neutral, providerStatus, "RETRIEVAL_FAILED", now);
                    return new PaymentSweepOutcome("RETRIEVAL_FAILED", true, null);
                }
                return PaymentSweepOutcome.unchanged();
            }
            case "CANCELLED" -> {
                if (PaymentEntity.STATUS_PENDING.equals(payment.getStatus())) {
                    stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_CANCELLED);
                    payment.markCancelled(now);
                    paymentRepository.saveAndFlush(payment);
                    OrderPaymentOutcome outcome =
                            orderPaymentPort.recordPaymentCancelledByGateway(payment.getOrderId(), now);
                    String result = outcome == OrderPaymentOutcome.TRANSITIONED
                            ? "RETRIEVAL_CANCELLED_ORDER_CANCELLED"
                            : "RETRIEVAL_CANCELLED_ORDER_UNCHANGED";
                    recordRetrievalEvent(payment, neutral, providerStatus, result, now);
                    return new PaymentSweepOutcome(result, true, null);
                }
                return PaymentSweepOutcome.unchanged();
            }
            case "CHARGEBACK" -> {
                if (PaymentEntity.STATUS_PAID.equals(payment.getStatus())) {
                    stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_CHARGEBACK);
                    payment.markChargeback(now);
                    paymentRepository.saveAndFlush(payment);
                    Map<String, Object> detail = new LinkedHashMap<>();
                    detail.put("origin", "SYSTEM");
                    detail.put("source", "RETRIEVAL");
                    detail.put("providerStatus", providerStatus);
                    detail.put("paymentId", payment.getId());
                    detail.put("orderId", payment.getOrderId());
                    auditRecorder.record(
                            null, null, "PAYMENT_CHARGEBACK", "PAYMENT", payment.getId(), null, null, detail);
                    recordRetrievalEvent(payment, neutral, providerStatus, "CHARGEBACK_RECORDED", now);
                    return new PaymentSweepOutcome("CHARGEBACK_RECORDED", true, null);
                }
                return PaymentSweepOutcome.unchanged();
            }
            default -> {
                if (PaymentEntity.STATUS_PENDING.equals(payment.getStatus())) {
                    recordRetrievalUnknownOnce(payment, providerStatus, now);
                }
                return new PaymentSweepOutcome("RETRIEVAL_UNKNOWN", false, null);
            }
        }
    }

    private void recordRetrievalEvent(
            PaymentEntity payment, String neutral, String providerStatus, String result, Instant now) {
        String dedup = "RETRIEVAL-" + IdempotencyHasher.sha256Hex(
                payment.getId() + "|" + neutral + "|" + providerStatus + "|" + IdempotencyHasher.sha256Hex(String.valueOf(now)));
        if (eventRepository.existsByProviderAndProviderEventId(payment.getProvider(), dedup)) {
            return;
        }
        PaymentEventEntity event = new PaymentEventEntity(
                payment.getProvider(),
                dedup,
                "RETRIEVAL_STATUS",
                payload(neutral, providerStatus),
                true,
                now);
        event.setPaymentId(payment.getId());
        event.setProcessingResult(result);
        event.setProcessedAt(now);
        eventRepository.saveAndFlush(event);
    }

    private void recordRetrievalUnknownOnce(PaymentEntity payment, String providerStatus, Instant now) {
        String dedup = "RETRIEVAL-UNKNOWN-" + payment.getId();
        if (eventRepository.existsByProviderAndProviderEventId(payment.getProvider(), dedup)) {
            return;
        }
        PaymentEventEntity event = new PaymentEventEntity(
                payment.getProvider(),
                dedup,
                "RETRIEVAL_STATUS",
                payload("PENDING", providerStatus),
                true,
                now);
        event.setPaymentId(payment.getId());
        event.setProcessingResult("RETRIEVAL_UNKNOWN_MANUAL_CHECK");
        event.setProcessedAt(now);
        eventRepository.saveAndFlush(event);
    }

    private static String payload(String neutral, String providerStatus) {
        Map<String, Object> safe = new LinkedHashMap<>();
        safe.put("source", "retrieval");
        safe.put("status", neutral);
        if (providerStatus != null) {
            safe.put("providerStatus", providerStatus.length() > 50 ? providerStatus.substring(0, 50) : providerStatus);
        }
        return "{\"source\":\"retrieval\",\"status\":\"" + neutral + "\"}";
    }
}
