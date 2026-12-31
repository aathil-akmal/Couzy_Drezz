package com.couzydrezz.payment.service;

import com.couzydrezz.auth.api.AuditRecorder;
import com.couzydrezz.common.api.IdempotencyHasher;
import com.couzydrezz.common.api.Money;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.notification.api.NotificationPort;
import com.couzydrezz.order.api.OrderPaymentContext;
import com.couzydrezz.order.api.OrderPaymentOutcome;
import com.couzydrezz.order.api.OrderPaymentPort;
import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.api.RefundService;
import com.couzydrezz.payment.api.RefundView;
import com.couzydrezz.payment.entity.PaymentEntity;
import com.couzydrezz.payment.entity.PaymentEventEntity;
import com.couzydrezz.payment.repository.PaymentEventRepository;
import com.couzydrezz.payment.repository.PaymentRepository;
import com.couzydrezz.user.api.AccountSummary;
import com.couzydrezz.user.api.UserAccountService;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Webhook signature/dedup/validation and state-guarded transitions
 * (Sections 6.6, 7.8, 9.3, 9.4 and 12.5). Heavy work is intentionally absent:
 * one transaction records the event and applies at most one state change. A
 * late success starts a SYSTEM refund in the same transaction and calls the
 * gateway only after commit.
 */
@Service
public class PaymentWebhookService {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookService.class);

    private static final String RESULT_INVALID_SIGNATURE = "INVALID_SIGNATURE";
    private static final String RESULT_LATE_SUCCESS = "LATE_SUCCESS_REFUND_REQUIRED";

    private final PaymentGateway gateway;
    private final PaymentRepository paymentRepository;
    private final PaymentEventRepository eventRepository;
    private final OrderPaymentPort orderPaymentPort;
    private final PaymentStateMachine stateMachine;
    private final RefundService refundService;
    private final UserAccountService userAccountService;
    private final NotificationPort notificationPort;
    private final AuditRecorder auditRecorder;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final AtomicLong validationMismatchAlerts = new AtomicLong();
    private final AtomicLong lateSuccessRefundAlerts = new AtomicLong();

    public PaymentWebhookService(
            PaymentGateway gateway,
            PaymentRepository paymentRepository,
            PaymentEventRepository eventRepository,
            OrderPaymentPort orderPaymentPort,
            PaymentStateMachine stateMachine,
            RefundService refundService,
            UserAccountService userAccountService,
            NotificationPort notificationPort,
            AuditRecorder auditRecorder,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.gateway = gateway;
        this.paymentRepository = paymentRepository;
        this.eventRepository = eventRepository;
        this.orderPaymentPort = orderPaymentPort;
        this.stateMachine = stateMachine;
        this.refundService = refundService;
        this.userAccountService = userAccountService;
        this.notificationPort = notificationPort;
        this.auditRecorder = auditRecorder;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public void handleWebhook(String providerPath, String rawBody, String contentType, Map<String, String> headers) {
        String requestedProvider = providerPath == null ? "" : providerPath.trim().toLowerCase();
        if (!gateway.providerKey().equalsIgnoreCase(requestedProvider)) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "RESOURCE_NOT_FOUND",
                    "Resource not found",
                    "The requested payment provider is not configured.");
        }

        PaymentGateway.PaymentWebhookEvent event;
        try {
            event = gateway.verifyAndParseWebhook(rawBody, contentType, headers == null ? Map.of() : headers);
        } catch (PaymentGateway.PaymentWebhookSignatureException exception) {
            recordInvalidSignature(exception.getEvent(), rawBody);
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SIGNATURE",
                    "Invalid signature",
                    "The webhook signature could not be verified.");
        }

        String provider = gateway.providerKey();
        AtomicReference<Long> systemRefundId = new AtomicReference<>();
        try {
            transactionTemplate.executeWithoutResult(status -> systemRefundId.set(applyValidEvent(provider, event)));
        } catch (DataIntegrityViolationException exception) {
            if (eventRepository.existsByProviderAndProviderEventId(provider, event.dedupKey())) {
                // Concurrent duplicate delivery: the first transaction applied the change.
                return;
            }
            throw exception;
        }
        Long refundId = systemRefundId.get();
        if (refundId != null) {
            try {
                refundService.processApiRefund(refundId);
            } catch (RuntimeException exception) {
                log.warn("System refund {} gateway call failed after commit: {}", refundId, exception.getMessage());
            }
        }
    }

    public long validationMismatchAlerts() {
        return validationMismatchAlerts.get();
    }

    public long lateSuccessRefundAlerts() {
        return lateSuccessRefundAlerts.get();
    }

    private void recordInvalidSignature(PaymentGateway.PaymentWebhookEvent event, String rawBody) {
        String provider = gateway.providerKey();
        String eventId = "INVALID-" + IdempotencyHasher.sha256Hex((event.dedupKey() == null ? "" : event.dedupKey())
                + "|"
                + (rawBody == null ? "" : rawBody));
        try {
            transactionTemplate.executeWithoutResult(status -> {
                if (eventRepository.existsByProviderAndProviderEventId(provider, eventId)) {
                    return;
                }
                PaymentEventEntity entity = new PaymentEventEntity(
                        provider,
                        eventId,
                        event.eventType() == null ? "PAYMENT_NOTIFICATION" : event.eventType(),
                        event.sanitizedPayload() == null || event.sanitizedPayload().isBlank()
                                ? "{}"
                                : event.sanitizedPayload(),
                        false,
                        event.receivedAt() == null ? clock.instant() : event.receivedAt());
                entity.setProcessingResult(RESULT_INVALID_SIGNATURE);
                entity.setProcessedAt(clock.instant());
                eventRepository.saveAndFlush(entity);
            });
        } catch (DataIntegrityViolationException ignored) {
            // The same invalid payload was already recorded.
        }
    }

    private Long applyValidEvent(String provider, PaymentGateway.PaymentWebhookEvent event) {
        if (eventRepository.existsByProviderAndProviderEventId(provider, event.dedupKey())) {
            return null; // duplicate delivery: 200, no second state change
        }
        Instant now = clock.instant();
        PaymentEventEntity eventEntity = new PaymentEventEntity(
                provider,
                event.dedupKey(),
                event.eventType() == null ? "PAYMENT_NOTIFICATION" : event.eventType(),
                event.sanitizedPayload() == null || event.sanitizedPayload().isBlank()
                        ? "{}"
                        : event.sanitizedPayload(),
                true,
                event.receivedAt() == null ? now : event.receivedAt());
        eventRepository.saveAndFlush(eventEntity);

        if (event.merchantId() == null || !gateway.expectedMerchantId().equals(event.merchantId())) {
            finish(eventEntity, "MERCHANT_MISMATCH", now);
            return null;
        }
        if (event.orderNumber() == null || event.orderNumber().isBlank()) {
            finish(eventEntity, "UNMATCHED_ORDER", now);
            return null;
        }
        Optional<OrderPaymentContext> orderOptional = orderPaymentPort.lockOrderForPayment(event.orderNumber());
        if (orderOptional.isEmpty()) {
            finish(eventEntity, "UNMATCHED_ORDER", now);
            return null;
        }
        OrderPaymentContext order = orderOptional.get();
        if (event.paymentReference() == null || event.paymentReference().isBlank()) {
            finish(eventEntity, "UNMATCHED_PAYMENT", now);
            return null;
        }
        Optional<PaymentEntity> paymentOptional =
                paymentRepository.findByProviderAndReferenceForUpdate(provider, event.paymentReference());
        if (paymentOptional.isEmpty()) {
            finish(eventEntity, "UNMATCHED_PAYMENT", now);
            return null;
        }
        PaymentEntity payment = paymentOptional.get();
        eventEntity.setPaymentId(payment.getId());
        if (!payment.getOrderId().equals(order.orderId())) {
            finish(eventEntity, "ORDER_MISMATCH", now);
            return null;
        }
        if (!amountAndCurrencyMatch(event, payment, order)) {
            validationMismatchAlerts.incrementAndGet();
            log.warn(
                    "Payment webhook validation mismatch for order {} payment {} (amount={} currency={})",
                    order.orderNumber(),
                    payment.getProviderReference(),
                    event.amount(),
                    event.currency());
            finish(eventEntity, "VALIDATION_MISMATCH", now);
            return null;
        }

        String statusCode = event.statusCode() == null ? "" : event.statusCode().trim();
        String result;
        boolean changed = false;
        Long systemRefundId = null;
        switch (statusCode) {
            case "0" -> result = "PENDING_RECEIVED";
            case "2" -> {
                if (PaymentEntity.STATUS_PENDING.equals(payment.getStatus())) {
                    stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_PAID);
                    applyMethodDetail(payment, event);
                    payment.markPaid(now);
                    changed = true;
                    OrderPaymentOutcome outcome = orderPaymentPort.recordPaymentSuccess(order.orderId(), now);
                    if (outcome == OrderPaymentOutcome.LATE_SUCCESS_ORDER_CANCELLED) {
                        lateSuccessRefundAlerts.incrementAndGet();
                        log.warn(
                                "Late payment success after order {} was cancelled; starting SYSTEM refund for payment {}",
                                order.orderNumber(),
                                payment.getId());
                        paymentRepository.saveAndFlush(payment);
                        RefundView refund = refundService.createSystemRefundInTransaction(
                                payment.getId(), "LATE_SUCCESS", now);
                        systemRefundId = refund.id();
                        result = RESULT_LATE_SUCCESS;
                    } else {
                        result = outcome == OrderPaymentOutcome.TRANSITIONED ? "APPLIED" : "PAID_ORDER_UNCHANGED";
                        enqueuePaymentConfirmed(order, payment, now);
                    }
                } else if (PaymentEntity.STATUS_CANCELLED.equals(payment.getStatus())
                        && PaymentEntity.STATUS_CANCELLED.equals(order.status())) {
                    // Late success for an order cancelled by expiry/customer: record PAID, never resurrect.
                    applyMethodDetail(payment, event);
                    payment.markPaid(now);
                    changed = true;
                    OrderPaymentOutcome outcome = orderPaymentPort.recordPaymentSuccess(order.orderId(), now);
                    if (outcome == OrderPaymentOutcome.LATE_SUCCESS_ORDER_CANCELLED) {
                        lateSuccessRefundAlerts.incrementAndGet();
                        log.warn(
                                "Late payment success after order {} expired/cancelled; starting SYSTEM refund for payment {}",
                                order.orderNumber(),
                                payment.getId());
                        paymentRepository.saveAndFlush(payment);
                        RefundView refund = refundService.createSystemRefundInTransaction(
                                payment.getId(), "LATE_SUCCESS", now);
                        systemRefundId = refund.id();
                        result = RESULT_LATE_SUCCESS;
                    } else {
                        result = "PAID_ORDER_UNCHANGED";
                    }
                } else if (PaymentEntity.STATUS_PAID.equals(payment.getStatus())) {
                    result = "IGNORED_ALREADY_PAID";
                } else {
                    result = "IGNORED_TERMINAL_STATE";
                }
            }
            case "-2" -> {
                if (PaymentEntity.STATUS_PENDING.equals(payment.getStatus())) {
                    stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_FAILED);
                    applyMethodDetail(payment, event);
                    payment.markFailed(
                            "PAYMENT_DECLINED",
                            truncate(event.statusMessage() == null || event.statusMessage().isBlank()
                                    ? "Payment declined by gateway."
                                    : event.statusMessage(), 500),
                            now);
                    changed = true;
                    result = "PAYMENT_FAILED";
                } else {
                    result = "IGNORED_TERMINAL_STATE";
                }
            }
            case "-1" -> {
                if (PaymentEntity.STATUS_PENDING.equals(payment.getStatus())) {
                    stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_CANCELLED);
                    applyMethodDetail(payment, event);
                    payment.markCancelled(now);
                    changed = true;
                    OrderPaymentOutcome outcome = orderPaymentPort.recordPaymentCancelledByGateway(order.orderId(), now);
                    result = outcome == OrderPaymentOutcome.TRANSITIONED
                            ? "PAYMENT_CANCELLED_ORDER_CANCELLED"
                            : "PAYMENT_CANCELLED_ORDER_UNCHANGED";
                } else {
                    result = "IGNORED_TERMINAL_STATE";
                }
            }
            case "-3" -> {
                if (PaymentEntity.STATUS_PAID.equals(payment.getStatus())) {
                    stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_CHARGEBACK);
                    payment.markChargeback(now);
                    changed = true;
                    result = "CHARGEBACK_RECORDED";
                    recordChargebackAudit(order, payment, now);
                } else {
                    result = "IGNORED_TERMINAL_STATE";
                }
            }
            default -> result = "UNKNOWN_STATUS";
        }
        if (changed) {
            paymentRepository.saveAndFlush(payment);
        }
        finish(eventEntity, result, now);
        return systemRefundId;
    }

    private void recordChargebackAudit(OrderPaymentContext order, PaymentEntity payment, Instant now) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("origin", "GATEWAY");
        detail.put("orderNumber", order.orderNumber());
        detail.put("paymentId", payment.getId());
        detail.put("provider", payment.getProvider());
        detail.put("providerReference", payment.getProviderReference());
        detail.put("amount", Money.format(payment.getAmount()));
        detail.put("currency", payment.getCurrency());
        detail.put("flaggedForAdmin", true);
        auditRecorder.record(null, null, "PAYMENT_CHARGEBACK", "PAYMENT", payment.getId(), null, null, detail);
    }

    private void enqueuePaymentConfirmed(OrderPaymentContext order, PaymentEntity payment, Instant now) {
        AccountSummary account = userAccountService.findAccountSummary(order.userId()).orElse(null);
        if (account == null || account.email() == null || account.email().isBlank()) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderNumber", order.orderNumber());
        payload.put("paymentReference", payment.getProviderReference());
        payload.put("amount", Money.format(payment.getAmount()));
        payload.put("currency", payment.getCurrency());
        payload.put("paidAt", now.toString());
        notificationPort.enqueueOrderEvent(
                "PAYMENT_CONFIRMED",
                account.email(),
                "Payment confirmed for order " + order.orderNumber(),
                payload,
                "PAYMENT_CONFIRMED:" + payment.getId());
    }

    private static boolean amountAndCurrencyMatch(
            PaymentGateway.PaymentWebhookEvent event, PaymentEntity payment, OrderPaymentContext order) {
        if (event.amount() == null || event.currency() == null) {
            return false;
        }
        if (event.amount().compareTo(payment.getAmount()) != 0
                || event.amount().compareTo(order.grandTotal()) != 0) {
            return false;
        }
        return event.currency().equalsIgnoreCase(payment.getCurrency())
                && event.currency().equalsIgnoreCase(order.currency());
    }

    private static void applyMethodDetail(PaymentEntity payment, PaymentGateway.PaymentWebhookEvent event) {
        if (event.method() != null && !event.method().isBlank()) {
            payment.setMethodDetail(truncate(event.method().trim(), 100));
        }
    }

    private static void finish(PaymentEventEntity eventEntity, String processingResult, Instant processedAt) {
        eventEntity.setProcessingResult(processingResult);
        eventEntity.setProcessedAt(processedAt);
    }

    private static String truncate(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}
