package com.couzydrezz.payment.service;

import com.couzydrezz.auth.api.AuditRecorder;
import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.api.IdempotencyHasher;
import com.couzydrezz.common.api.Money;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.notification.api.NotificationPort;
import com.couzydrezz.order.api.OrderPaymentContext;
import com.couzydrezz.order.api.OrderPaymentPort;
import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.api.RefundService;
import com.couzydrezz.payment.api.RefundView;
import com.couzydrezz.payment.entity.PaymentEntity;
import com.couzydrezz.payment.entity.RefundEntity;
import com.couzydrezz.payment.repository.PaymentEventRepository;
import com.couzydrezz.payment.repository.PaymentRepository;
import com.couzydrezz.payment.repository.RefundRepository;
import com.couzydrezz.user.api.AccountSummary;
import com.couzydrezz.user.api.UserAccountService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Refund records, confirmation/cancellation, gateway calls after commit and
 * follow-up transitions (Sections 7.15, 9.5, 9.6 and 12.5).
 */
@Service
public class RefundServiceImpl implements RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundServiceImpl.class);

    private static final String ACTION_REQUESTED = "REFUND_REQUESTED";
    private static final String ACTION_ACCEPTED = "REFUND_ACCEPTED";
    private static final String ACTION_REJECTED = "REFUND_REJECTED";
    private static final String ACTION_TIMEOUT = "REFUND_TIMEOUT";
    private static final String ACTION_CONFIRMED = "REFUND_CONFIRMED";
    private static final String ACTION_CANCELLED = "REFUND_CANCELLED";

    private static final Set<String> CARD_METHODS = Set.of("VISA", "MASTERCARD", "AMEX", "DISCOVER", "DINERS");
    private static final Duration API_STUCK_AFTER = Duration.ofMinutes(5);
    private static final Duration API_ESCALATION_AFTER = Duration.ofHours(24);
    private static final Duration MANUAL_ESCALATION_AFTER = Duration.ofHours(48);

    private final RefundRepository refundRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentEventRepository eventRepository;
    private final PaymentGateway gateway;
    private final PaymentStateMachine paymentStateMachine;
    private final RefundStateMachine refundStateMachine;
    private final AuditRecorder auditRecorder;
    private final OrderPaymentPort orderPaymentPort;
    private final UserAccountService userAccountService;
    private final NotificationPort notificationPort;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public RefundServiceImpl(
            RefundRepository refundRepository,
            PaymentRepository paymentRepository,
            PaymentEventRepository eventRepository,
            PaymentGateway gateway,
            PaymentStateMachine paymentStateMachine,
            RefundStateMachine refundStateMachine,
            AuditRecorder auditRecorder,
            OrderPaymentPort orderPaymentPort,
            UserAccountService userAccountService,
            NotificationPort notificationPort,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.refundRepository = refundRepository;
        this.paymentRepository = paymentRepository;
        this.eventRepository = eventRepository;
        this.gateway = gateway;
        this.paymentStateMachine = paymentStateMachine;
        this.refundStateMachine = refundStateMachine;
        this.auditRecorder = auditRecorder;
        this.orderPaymentPort = orderPaymentPort;
        this.userAccountService = userAccountService;
        this.notificationPort = notificationPort;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public RefundView requestAdminRefund(
            long paymentId,
            String idempotencyKey,
            BigDecimal requestedAmount,
            String reason,
            String note,
            long actorUserId,
            String ipAddress,
            String userAgent,
            String method,
            String path) {
        String key = requireIdempotencyKey(idempotencyKey);
        String normalizedReason = requireReason(reason);
        String normalizedNote = optionalNote(note);
        Map<String, Object> canonical = new LinkedHashMap<>();
        canonical.put("reason", normalizedReason);
        canonical.put("amount", requestedAmount == null ? null : requestedAmount.stripTrailingZeros().toPlainString());
        canonical.put("note", normalizedNote);
        String requestHash = IdempotencyHasher.hash(
                method == null || method.isBlank() ? "POST" : method,
                path == null || path.isBlank() ? "/api/v1/admin/payments/" + paymentId + "/refunds" : path,
                canonical);

        Registration registration = transactionTemplate.execute(status -> requestAdminRefundInTransaction(
                paymentId,
                key,
                requestHash,
                requestedAmount,
                normalizedReason,
                normalizedNote,
                actorUserId,
                ipAddress,
                userAgent));
        if (registration == null) {
            throw new IllegalStateException("Refund request returned no result.");
        }
        if (registration.replay()) {
            return registration.view();
        }
        if (RefundEntity.MODE_API.equals(registration.view().mode())
                && RefundEntity.STATUS_REQUESTED.equals(registration.view().status())) {
            RefundView processed = processApiRefund(registration.view().id());
            if ("UNAVAILABLE".equals(processed.providerStatus())) {
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        "PAYMENT_PROVIDER_ERROR",
                        "Payment provider error",
                        "The payment provider is unavailable; the refund stays pending for follow-up.");
            }
            return processed;
        }
        return registration.view();
    }

    private Registration requestAdminRefundInTransaction(
            long paymentId,
            String idempotencyKey,
            String requestHash,
            BigDecimal requestedAmount,
            String reason,
            String note,
            long actorUserId,
            String ipAddress,
            String userAgent) {
        Instant now = clock.instant();
        PaymentEntity payment = paymentRepository
                .findByIdForUpdate(paymentId)
                .orElseThrow(() -> resourceNotFound("The payment does not exist."));
        Optional<RefundEntity> existing = refundRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            RefundEntity refund = existing.get();
            if (refund.getPaymentId() != paymentId || !Objects.equals(refund.getIdempotencyRequestHash(), requestHash)) {
                throw idempotencyReused();
            }
            return new Registration(toView(refund, payment, now), true);
        }
        if (PaymentEntity.PROVIDER_COD.equalsIgnoreCase(payment.getProvider())) {
            return recordOfflineCodRefund(
                    payment, idempotencyKey, requestHash, requestedAmount, reason, note, actorUserId, ipAddress, userAgent, now);
        }
        if (!PaymentEntity.STATUS_PAID.equals(payment.getStatus())) {
            throw invalidTransition("Only a PAID online payment can be refunded.");
        }
        requireFullRefund(requestedAmount, payment.getAmount());
        String mode = modeFor(payment);
        String initialStatus = RefundEntity.MODE_API.equals(mode)
                ? RefundEntity.STATUS_REQUESTED
                : RefundEntity.STATUS_MANUAL_PENDING;
        paymentStateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_REFUND_PENDING);
        payment.markRefundPending(now);
        paymentRepository.saveAndFlush(payment);
        RefundEntity refund = new RefundEntity(
                payment.getId(),
                payment.getOrderId(),
                idempotencyKey,
                requestHash,
                payment.getAmount(),
                payment.getCurrency(),
                mode,
                initialStatus,
                reason,
                note,
                RefundEntity.ORIGIN_ADMIN,
                actorUserId,
                now);
        RefundEntity saved = refundRepository.saveAndFlush(refund);
        audit(ACTION_REQUESTED, saved, actorUserId, ipAddress, userAgent, Map.of("reasonCode", "ADMIN_REFUND"));
        return new Registration(toView(saved, payment, now), false);
    }

    private Registration recordOfflineCodRefund(
            PaymentEntity payment,
            String idempotencyKey,
            String requestHash,
            BigDecimal requestedAmount,
            String reason,
            String note,
            long actorUserId,
            String ipAddress,
            String userAgent,
            Instant now) {
        if (!PaymentEntity.STATUS_PAID.equals(payment.getStatus())) {
            throw invalidTransition("Only a collected PAID cash-on-delivery payment can be refunded offline.");
        }
        if (note == null || note.isBlank()) {
            throw validation("note", "A note is required when recording a cash-on-delivery refund offline.");
        }
        requireFullRefund(requestedAmount, payment.getAmount());
        paymentStateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_REFUNDED);
        payment.markRefunded(now);
        paymentRepository.saveAndFlush(payment);
        RefundEntity refund = new RefundEntity(
                payment.getId(),
                payment.getOrderId(),
                idempotencyKey,
                requestHash,
                payment.getAmount(),
                payment.getCurrency(),
                RefundEntity.MODE_MANUAL,
                RefundEntity.STATUS_COMPLETED,
                reason,
                note,
                RefundEntity.ORIGIN_ADMIN,
                actorUserId,
                now);
        refund.markCompleted(actorUserId, "OFFLINE_COD", now);
        refund.setNote(note);
        RefundEntity saved = refundRepository.saveAndFlush(refund);
        audit(ACTION_REQUESTED, saved, actorUserId, ipAddress, userAgent, Map.of("reasonCode", "OFFLINE_COD"));
        audit(ACTION_CONFIRMED, saved, actorUserId, ipAddress, userAgent, Map.of("offlineCod", true, "note", note));
        enqueueRefundCompleted(saved, payment);
        return new Registration(toView(saved, payment, now), false);
    }

    @Override
    public RefundView confirmRefund(
            long refundId, String note, long actorUserId, String ipAddress, String userAgent) {
        String normalizedNote = optionalNote(note);
        RefundView view = transactionTemplate.execute(status -> {
            Instant now = clock.instant();
            RefundEntity refund = refundRepository
                    .findByIdForUpdate(refundId)
                    .orElseThrow(() -> resourceNotFound("The refund does not exist."));
            if (!RefundEntity.MODE_API.equals(refund.getMode())
                    && !RefundEntity.STATUS_MANUAL_PENDING.equals(refund.getStatus())) {
                throw invalidTransition("Only a MANUAL_PENDING refund can be confirmed manually.");
            }
            if (RefundEntity.MODE_API.equals(refund.getMode())
                    && !RefundEntity.STATUS_PROCESSING.equals(refund.getStatus())) {
                throw invalidTransition("Only a PROCESSING or MANUAL_PENDING refund can be confirmed.");
            }
            refundStateMachine.assertTransition(refund.getStatus(), RefundEntity.STATUS_COMPLETED);
            PaymentEntity payment = paymentRepository
                    .findByIdForUpdate(refund.getPaymentId())
                    .orElseThrow(() -> resourceNotFound("The payment does not exist."));
            paymentStateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_REFUNDED);
            String providerStatus = RefundEntity.MODE_API.equals(refund.getMode()) ? "CONFIRMED" : "MANUAL_CONFIRMED";
            refund.markCompleted(actorUserId, providerStatus, now);
            if (normalizedNote != null) {
                refund.setNote(normalizedNote);
            }
            payment.markRefunded(now);
            if (refund.getProviderReference() != null) {
                payment.setProviderRefundReference(refund.getProviderReference());
            }
            refundRepository.saveAndFlush(refund);
            paymentRepository.saveAndFlush(payment);
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("mode", refund.getMode());
            if (normalizedNote != null) {
                detail.put("note", normalizedNote);
            }
            audit(ACTION_CONFIRMED, refund, actorUserId, ipAddress, userAgent, detail);
            enqueueRefundCompleted(refund, payment);
            return toView(refund, payment, now);
        });
        return requireView(view);
    }

    @Override
    public RefundView cancelRefund(
            long refundId, String note, long actorUserId, String ipAddress, String userAgent) {
        String normalizedNote = optionalNote(note);
        RefundView view = transactionTemplate.execute(status -> {
            Instant now = clock.instant();
            RefundEntity refund = refundRepository
                    .findByIdForUpdate(refundId)
                    .orElseThrow(() -> resourceNotFound("The refund does not exist."));
            if (!RefundEntity.STATUS_REQUESTED.equals(refund.getStatus())
                    && !RefundEntity.STATUS_MANUAL_PENDING.equals(refund.getStatus())) {
                throw invalidTransition("Only a REQUESTED or MANUAL_PENDING refund can be cancelled.");
            }
            refundStateMachine.assertTransition(refund.getStatus(), RefundEntity.STATUS_CANCELLED);
            PaymentEntity payment = paymentRepository
                    .findByIdForUpdate(refund.getPaymentId())
                    .orElseThrow(() -> resourceNotFound("The payment does not exist."));
            paymentStateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_PAID);
            refund.markCancelled(now);
            if (normalizedNote != null) {
                refund.setNote(normalizedNote);
            }
            payment.returnToPaid(now);
            refundRepository.saveAndFlush(refund);
            paymentRepository.saveAndFlush(payment);
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("mode", refund.getMode());
            if (normalizedNote != null) {
                detail.put("note", normalizedNote);
            }
            audit(ACTION_CANCELLED, refund, actorUserId, ipAddress, userAgent, detail);
            return toView(refund, payment, now);
        });
        return requireView(view);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RefundView startRefundForCancelledOrder(
            long paymentId, String origin, Long actorUserId, String reason, Instant now) {
        String normalizedOrigin = origin == null ? RefundEntity.ORIGIN_ADMIN : origin.trim().toUpperCase(Locale.ROOT);
        if (!RefundEntity.ORIGIN_ADMIN.equals(normalizedOrigin) && !RefundEntity.ORIGIN_CUSTOMER.equals(normalizedOrigin)) {
            throw new IllegalArgumentException("Cancellation refunds must be ADMIN or CUSTOMER origin.");
        }
        Long requestedBy = RefundEntity.ORIGIN_SYSTEM.equals(normalizedOrigin) ? null : actorUserId;
        PaymentEntity payment = paymentRepository
                .findByIdForUpdate(paymentId)
                .orElseThrow(() -> resourceNotFound("The payment does not exist."));
        if (PaymentEntity.PROVIDER_COD.equalsIgnoreCase(payment.getProvider())) {
            throw invalidTransition("Cash-on-delivery payments do not start online refunds.");
        }
        String key = truncate("ORD-" + paymentId + "-" + normalizedOrigin, 64);
        String hash = IdempotencyHasher.sha256Hex(paymentId + "|CANCEL|" + normalizedOrigin);
        Optional<RefundEntity> existing = refundRepository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return toView(existing.get(), payment, now);
        }
        if (!PaymentEntity.STATUS_PAID.equals(payment.getStatus())) {
            throw invalidTransition("Only a PAID online payment can be refunded.");
        }
        String normalizedReason = reason == null || reason.isBlank() ? "Order cancelled" : truncate(reason.trim(), 500);
        paymentStateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_REFUND_PENDING);
        payment.markRefundPending(now);
        paymentRepository.saveAndFlush(payment);
        String mode = modeFor(payment);
        String initialStatus = RefundEntity.MODE_API.equals(mode)
                ? RefundEntity.STATUS_REQUESTED
                : RefundEntity.STATUS_MANUAL_PENDING;
        RefundEntity refund = new RefundEntity(
                payment.getId(),
                payment.getOrderId(),
                key,
                hash,
                payment.getAmount(),
                payment.getCurrency(),
                mode,
                initialStatus,
                normalizedReason,
                null,
                normalizedOrigin,
                requestedBy,
                now);
        RefundEntity saved = refundRepository.saveAndFlush(refund);
        audit(ACTION_REQUESTED, saved, requestedBy, null, null, Map.of("reasonCode", "ORDER_CANCELLED"));
        return toView(saved, payment, now);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RefundView startSystemRefundForLateSuccess(long paymentId, Instant now) {
        return createSystemRefundInTransaction(paymentId, "LATE_SUCCESS", now);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RefundView createSystemRefundInTransaction(long paymentId, String reasonCode, Instant now) {
        String normalizedCode = (reasonCode == null || reasonCode.isBlank())
                ? "LATE_SUCCESS"
                : reasonCode.trim().toUpperCase(Locale.ROOT);
        PaymentEntity payment = paymentRepository
                .findByIdForUpdate(paymentId)
                .orElseThrow(() -> resourceNotFound("The payment does not exist."));
        if (PaymentEntity.PROVIDER_COD.equalsIgnoreCase(payment.getProvider())) {
            throw invalidTransition("Cash-on-delivery payments do not start system refunds.");
        }
        String key = truncate("SYS-" + paymentId + "-" + normalizedCode, 64);
        String hash = IdempotencyHasher.sha256Hex(paymentId + " | " + normalizedCode + " | SYSTEM");
        Optional<RefundEntity> existing = refundRepository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return toView(existing.get(), payment, now);
        }
        if (!PaymentEntity.STATUS_PAID.equals(payment.getStatus())) {
            // A concurrent path may already have reserved a refund for this payment.
            List<RefundEntity> forPayment = refundRepository.findByPaymentIdOrderByIdAsc(paymentId);
            if (!forPayment.isEmpty()) {
                return toView(forPayment.get(forPayment.size() - 1), payment, now);
            }
            throw invalidTransition("Only a PAID online payment can start a system refund.");
        }
        String reason = "LATE_SUCCESS".equals(normalizedCode)
                ? "Late payment success after order cancellation"
                : "System refund " + normalizedCode;
        paymentStateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_REFUND_PENDING);
        payment.markRefundPending(now);
        paymentRepository.saveAndFlush(payment);
        String mode = modeFor(payment);
        String initialStatus = RefundEntity.MODE_API.equals(mode)
                ? RefundEntity.STATUS_REQUESTED
                : RefundEntity.STATUS_MANUAL_PENDING;
        RefundEntity refund = new RefundEntity(
                payment.getId(),
                payment.getOrderId(),
                key,
                hash,
                payment.getAmount(),
                payment.getCurrency(),
                mode,
                initialStatus,
                reason,
                null,
                RefundEntity.ORIGIN_SYSTEM,
                null,
                now);
        RefundEntity saved = refundRepository.saveAndFlush(refund);
        audit(ACTION_REQUESTED, saved, null, null, null, Map.of("reasonCode", normalizedCode));
        return toView(saved, payment, now);
    }

    @Override
    public RefundView processApiRefund(long refundId) {
        RefundEntity refund = refundRepository.findById(refundId).orElse(null);
        if (refund == null) {
            throw resourceNotFound("The refund does not exist.");
        }
        if (!RefundEntity.MODE_API.equals(refund.getMode())
                || !RefundEntity.STATUS_REQUESTED.equals(refund.getStatus())) {
            return toView(refund);
        }
        PaymentEntity payment = paymentRepository.findById(refund.getPaymentId()).orElse(null);
        if (payment == null) {
            return toView(refund);
        }
        String orderNumber = orderPaymentPort
                .findOrderPaymentContext(payment.getOrderId())
                .map(OrderPaymentContext::orderNumber)
                .orElse("");
        PaymentGateway.RefundRequest request = new PaymentGateway.RefundRequest(
                payment.getProviderReference(),
                orderNumber,
                refund.getAmount(),
                refund.getCurrency(),
                refund.getReason(),
                payment.getMethodDetail(),
                refund.getIdempotencyKey());
        try {
            PaymentGateway.RefundResult result = gateway.refund(request);
            if (result == null) {
                return applyTimeout(refundId, "UNAVAILABLE", "Fake gateway returned no refund result.");
            }
            if ("NOT_SUPPORTED".equalsIgnoreCase(result.outcome())) {
                return applyFailure(refundId, "NOT_SUPPORTED");
            }
            return applyAccepted(refundId, result);
        } catch (PaymentGateway.PaymentGatewayException exception) {
            PaymentGateway.PaymentGatewayException.Kind kind = exception.getKind();
            if (kind == PaymentGateway.PaymentGatewayException.Kind.REJECTED
                    || kind == PaymentGateway.PaymentGatewayException.Kind.NOT_SUPPORTED) {
                return applyFailure(refundId, kind.name());
            }
            log.warn("Refund {} gateway {}: {}", refundId, kind, exception.getMessage());
            return applyTimeout(refundId, kind.name(), exception.getMessage());
        } catch (RuntimeException exception) {
            log.warn("Refund {} gateway call failed: {}", refundId, exception.getMessage());
            return applyTimeout(refundId, "UNAVAILABLE", exception.getMessage());
        }
    }

    private RefundView applyAccepted(long refundId, PaymentGateway.RefundResult result) {
        RefundView view = transactionTemplate.execute(status -> {
            Instant now = clock.instant();
            RefundEntity refund = refundRepository.findByIdForUpdate(refundId).orElseThrow();
            if (!RefundEntity.STATUS_REQUESTED.equals(refund.getStatus())) {
                return toView(refund, now);
            }
            refundStateMachine.assertTransition(refund.getStatus(), RefundEntity.STATUS_PROCESSING);
            refund.markProcessing(result.providerReference(), result.providerStatus(), now);
            PaymentEntity payment = paymentRepository.findByIdForUpdate(refund.getPaymentId()).orElse(null);
            if (payment != null) {
                payment.setProviderRefundReference(result.providerReference());
            }
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("providerStatus", result.providerStatus());
            detail.put("providerReference", result.providerReference());
            audit(ACTION_ACCEPTED, refund, refundActor(refund), null, null, detail);
            if ("REFUNDED".equalsIgnoreCase(result.providerStatus())) {
                // The fake adapter can settle instantly (CONFIRMED lifecycle step).
                refundStateMachine.assertTransition(refund.getStatus(), RefundEntity.STATUS_COMPLETED);
                refund.markCompleted(null, "REFUNDED", now);
                if (payment != null) {
                    if (PaymentEntity.STATUS_REFUND_PENDING.equals(payment.getStatus())) {
                        paymentStateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_REFUNDED);
                        payment.markRefunded(now);
                    }
                    payment.touch(now);
                    paymentRepository.saveAndFlush(payment);
                }
                refundRepository.saveAndFlush(refund);
                Map<String, Object> confirmDetail = new LinkedHashMap<>();
                confirmDetail.put("automatic", true);
                confirmDetail.put("providerStatus", "REFUNDED");
                audit(ACTION_CONFIRMED, refund, null, null, null, confirmDetail);
                if (payment != null) {
                    enqueueRefundCompleted(refund, payment);
                }
                return toView(refund, payment, now);
            }
            refundRepository.saveAndFlush(refund);
            if (payment != null) {
                payment.touch(now);
                paymentRepository.saveAndFlush(payment);
            }
            return toView(refund, payment, now);
        });
        return requireView(view);
    }

    private RefundView applyFailure(long refundId, String providerStatus) {
        RefundView view = transactionTemplate.execute(status -> {
            Instant now = clock.instant();
            RefundEntity refund = refundRepository.findByIdForUpdate(refundId).orElseThrow();
            if (!RefundEntity.STATUS_REQUESTED.equals(refund.getStatus())) {
                return toView(refund, now);
            }
            refundStateMachine.assertTransition(refund.getStatus(), RefundEntity.STATUS_FAILED);
            refund.markFailed(providerStatus, now);
            refundRepository.saveAndFlush(refund);
            PaymentEntity payment = paymentRepository.findByIdForUpdate(refund.getPaymentId()).orElse(null);
            if (payment != null && PaymentEntity.STATUS_REFUND_PENDING.equals(payment.getStatus())) {
                paymentStateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_PAID);
                payment.returnToPaid(now);
                paymentRepository.saveAndFlush(payment);
            }
            audit(ACTION_REJECTED, refund, refundActor(refund), null, null, Map.of("providerStatus", providerStatus));
            return toView(refund, payment, now);
        });
        return requireView(view);
    }

    private RefundView applyTimeout(long refundId, String kind, String message) {
        RefundView view = transactionTemplate.execute(status -> {
            Instant now = clock.instant();
            RefundEntity refund = refundRepository.findByIdForUpdate(refundId).orElseThrow();
            if (!RefundEntity.STATUS_REQUESTED.equals(refund.getStatus())) {
                return toView(refund, now);
            }
            refundStateMachine.assertTransition(refund.getStatus(), RefundEntity.STATUS_PROCESSING);
            refund.markProcessing(null, kind, now);
            refundRepository.saveAndFlush(refund);
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("providerStatus", kind);
            if (message != null) {
                detail.put("message", truncate(message, 200));
            }
            audit(ACTION_TIMEOUT, refund, refundActor(refund), null, null, detail);
            return toView(refund, now);
        });
        return requireView(view);
    }

    @Override
    public RefundView applyGatewayStatus(long refundId, PaymentGateway.PaymentStatus status, Instant now) {
        RefundView view = transactionTemplate.execute(txStatus -> {
            RefundEntity refund = refundRepository.findByIdForUpdate(refundId).orElseThrow();
            if (refundStateMachine.isTerminal(refund.getStatus())) {
                return toView(refund, now);
            }
            String neutral = status == null || status.status() == null
                    ? "UNKNOWN"
                    : status.status().trim().toUpperCase(Locale.ROOT);
            PaymentEntity payment = paymentRepository.findByIdForUpdate(refund.getPaymentId()).orElse(null);
            if ("REFUNDED".equals(neutral)) {
                if (RefundEntity.STATUS_REQUESTED.equals(refund.getStatus())) {
                    refundStateMachine.assertTransition(refund.getStatus(), RefundEntity.STATUS_PROCESSING);
                    refund.markProcessing(null, "REFUNDED", now);
                }
                refundStateMachine.assertTransition(refund.getStatus(), RefundEntity.STATUS_COMPLETED);
                refund.markCompleted(null, "REFUNDED", now);
                if (payment != null) {
                    if (PaymentEntity.STATUS_REFUND_PENDING.equals(payment.getStatus())) {
                        paymentStateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_REFUNDED);
                        payment.markRefunded(now);
                    }
                    if (refund.getProviderReference() != null) {
                        payment.setProviderRefundReference(refund.getProviderReference());
                    }
                    payment.touch(now);
                    paymentRepository.saveAndFlush(payment);
                }
                refundRepository.saveAndFlush(refund);
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("automatic", true);
                detail.put("providerStatus", "REFUNDED");
                audit(ACTION_CONFIRMED, refund, null, null, null, detail);
                if (payment != null) {
                    enqueueRefundCompleted(refund, payment);
                }
                return toView(refund, payment, now);
            }
            if (neutral.startsWith("REFUND") || "REFUND_PENDING".equals(neutral)) {
                String providerStatus = status == null ? null : status.providerStatus();
                if (RefundEntity.STATUS_REQUESTED.equals(refund.getStatus())) {
                    refundStateMachine.assertTransition(refund.getStatus(), RefundEntity.STATUS_PROCESSING);
                    refund.markProcessing(null, providerStatus, now);
                } else {
                    refund.updateProviderStatus(providerStatus, now);
                }
                refundRepository.saveAndFlush(refund);
            }
            return toView(refund, payment, now);
        });
        return requireView(view);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RefundView> findById(long refundId) {
        return refundRepository.findById(refundId).map(this::toView);
    }

    @Override
    @Transactional(readOnly = true)
    public com.couzydrezz.common.api.PageResponse<RefundView> listRefunds(
            String status, String mode, Instant from, Instant to, int page, int pageSize) {
        if (page < 1) {
            throw validation("page", "Page must be 1 or greater.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw validation("pageSize", "Page size must be between 1 and 100.");
        }
        String normalizedStatus = null;
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status.trim())) {
            normalizedStatus = status.trim().toUpperCase(Locale.ROOT);
            if (!Set.of(
                            RefundEntity.STATUS_REQUESTED,
                            RefundEntity.STATUS_PROCESSING,
                            RefundEntity.STATUS_MANUAL_PENDING,
                            RefundEntity.STATUS_COMPLETED,
                            RefundEntity.STATUS_FAILED,
                            RefundEntity.STATUS_CANCELLED)
                    .contains(normalizedStatus)) {
                throw validation("status", "Unsupported refund status.");
            }
        }
        String normalizedMode = null;
        if (mode != null && !mode.isBlank() && !"ALL".equalsIgnoreCase(mode.trim())) {
            normalizedMode = mode.trim().toUpperCase(Locale.ROOT);
            if (!RefundEntity.MODE_API.equals(normalizedMode) && !RefundEntity.MODE_MANUAL.equals(normalizedMode)) {
                throw validation("mode", "Mode must be API or MANUAL.");
            }
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw validation("from", "from must not be after to.");
        }
        String finalStatus = normalizedStatus;
        String finalMode = normalizedMode;
        org.springframework.data.jpa.domain.Specification<RefundEntity> specification = (root, query, builder) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new java.util.ArrayList<>();
            if (finalStatus != null) {
                predicates.add(builder.equal(root.get("status"), finalStatus));
            }
            if (finalMode != null) {
                predicates.add(builder.equal(root.get("mode"), finalMode));
            }
            if (from != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return builder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        org.springframework.data.domain.Page<RefundEntity> result = refundRepository.findAll(
                specification,
                org.springframework.data.domain.PageRequest.of(
                        page - 1,
                        pageSize,
                        org.springframework.data.domain.Sort.by(
                                org.springframework.data.domain.Sort.Order.desc("createdAt"),
                                org.springframework.data.domain.Sort.Order.desc("id"))));
        Instant now = clock.instant();
        List<RefundView> items = result.getContent().stream().map(refund -> toView(refund, now)).toList();
        return com.couzydrezz.common.api.PageResponse.of(items, page, pageSize, result.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public List<RefundView> findRefundsForOrder(long orderId) {
        return refundRepository.findByOrderIdOrderByIdAsc(orderId).stream().map(this::toView).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RefundView> findRefundsForPayment(long paymentId) {
        return refundRepository.findByPaymentIdOrderByIdAsc(paymentId).stream().map(this::toView).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RefundView> findFollowUpCandidates(Instant now, int limit) {
        int bounded = Math.max(1, Math.min(limit, 200));
        return refundRepository.findApiFollowUpCandidates(PageRequest.of(0, bounded)).stream()
                .map(refund -> toView(refund, now))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RefundView> findManualEscalationCandidates(Instant now, Instant cutoff, int limit) {
        int bounded = Math.max(1, Math.min(limit, 200));
        return refundRepository.findManualPendingBefore(cutoff, PageRequest.of(0, bounded)).stream()
                .map(refund -> toView(refund, now))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> findUnrefundedLateSuccessPaymentIds(int limit) {
        int bounded = Math.max(1, Math.min(limit, 200));
        return eventRepository.findPaymentIdsWithResultAndNoRefund(
                "LATE_SUCCESS_REFUND_REQUIRED", PageRequest.of(0, bounded));
    }

    private RefundView toView(RefundEntity refund) {
        return toView(refund, clock.instant());
    }

    private RefundView toView(RefundEntity refund, Instant now) {
        PaymentEntity payment = paymentRepository.findById(refund.getPaymentId()).orElse(null);
        return toView(refund, payment, now);
    }

    private static RefundView toView(RefundEntity refund, PaymentEntity payment, Instant now) {
        boolean stuckTimeout = RefundEntity.STATUS_PROCESSING.equals(refund.getStatus())
                && ("TIMEOUT".equals(refund.getProviderStatus()) || "UNAVAILABLE".equals(refund.getProviderStatus()));
        boolean apiStuck = RefundEntity.MODE_API.equals(refund.getMode())
                && RefundEntity.STATUS_REQUESTED.equals(refund.getStatus())
                && refund.getCreatedAt() != null
                && refund.getCreatedAt().isBefore(now.minus(API_STUCK_AFTER));
        boolean escalated = (RefundEntity.MODE_API.equals(refund.getMode())
                        && !RefundStateMachineStatus.isTerminal(refund.getStatus())
                        && refund.getCreatedAt() != null
                        && refund.getCreatedAt().isBefore(now.minus(API_ESCALATION_AFTER)))
                || (RefundEntity.STATUS_MANUAL_PENDING.equals(refund.getStatus())
                        && refund.getCreatedAt() != null
                        && refund.getCreatedAt().isBefore(now.minus(MANUAL_ESCALATION_AFTER)));
        boolean flagged = escalated || stuckTimeout || apiStuck;
        return new RefundView(
                refund.getId(),
                refund.getPaymentId(),
                refund.getOrderId(),
                refund.getAmount(),
                refund.getCurrency(),
                refund.getMode(),
                refund.getStatus(),
                refund.getReason(),
                refund.getNote(),
                refund.getOrigin(),
                refund.getProviderReference(),
                refund.getProviderStatus(),
                refund.getRequestedByUserId(),
                refund.getConfirmedByUserId(),
                refund.getConfirmedAt(),
                refund.getCreatedAt(),
                refund.getUpdatedAt(),
                payment == null ? null : payment.getProvider(),
                payment == null ? null : payment.getProviderReference(),
                escalated,
                flagged);
    }

    private void audit(
            String action,
            RefundEntity refund,
            Long actorUserId,
            String ipAddress,
            String userAgent,
            Map<String, Object> extra) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("origin", refund.getOrigin());
        detail.put("paymentId", refund.getPaymentId());
        detail.put("orderId", refund.getOrderId());
        detail.put("mode", refund.getMode());
        detail.put("status", refund.getStatus());
        detail.put("amount", Money.format(refund.getAmount()));
        detail.put("currency", refund.getCurrency());
        if (extra != null) {
            detail.putAll(extra);
        }
        String actorEmail = actorUserId == null
                ? null
                : userAccountService.findAccountSummary(actorUserId).map(AccountSummary::email).orElse(null);
        auditRecorder.record(actorUserId, actorEmail, action, "REFUND", refund.getId(), ipAddress, userAgent, detail);
    }

    private void enqueueRefundCompleted(RefundEntity refund, PaymentEntity payment) {
        Optional<OrderPaymentContext> order = orderPaymentPort.findOrderPaymentContext(refund.getOrderId());
        if (order.isEmpty()) {
            return;
        }
        AccountSummary account = userAccountService.findAccountSummary(order.get().userId()).orElse(null);
        if (account == null || account.email() == null || account.email().isBlank()) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderNumber", order.get().orderNumber());
        payload.put("amount", Money.format(refund.getAmount()));
        payload.put("currency", refund.getCurrency());
        payload.put("reference", refund.getProviderReference() == null ? refund.getIdempotencyKey() : refund.getProviderReference());
        payload.put("reason", refund.getReason());
        payload.put("paymentProvider", payment == null ? null : payment.getProvider());
        notificationPort.enqueueOrderEvent(
                "REFUND_COMPLETED",
                account.email(),
                "Your Couzy Drezz refund has been completed",
                payload,
                "REFUND_COMPLETED:" + refund.getId());
    }

    private static String modeFor(PaymentEntity payment) {
        // Retrieval-discovered payments can arrive without a method detail; card
        // refunds via the gateway API are the default for gateway payments, and
        // only an explicitly recognised non-card method uses the manual branch.
        String method = payment.getMethodDetail() == null
                ? ""
                : payment.getMethodDetail().trim().toUpperCase(Locale.ROOT);
        if (method.isEmpty() || CARD_METHODS.contains(method)) {
            return RefundEntity.MODE_API;
        }
        return RefundEntity.MODE_MANUAL;
    }

    private static Long refundActor(RefundEntity refund) {
        return RefundEntity.ORIGIN_SYSTEM.equals(refund.getOrigin()) ? null : refund.getRequestedByUserId();
    }

    private static void requireFullRefund(BigDecimal requestedAmount, BigDecimal paymentAmount) {
        if (requestedAmount != null && requestedAmount.compareTo(paymentAmount) != 0) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "PARTIAL_REFUND_UNSUPPORTED",
                    "Partial refunds are not supported",
                    "Only a full refund of the payment amount is supported.");
        }
    }

    private static String requireIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw validation("Idempotency-Key", "Idempotency-Key header is required.");
        }
        String trimmed = rawKey.trim();
        if (trimmed.length() > 64) {
            throw validation("Idempotency-Key", "Idempotency-Key must be at most 64 characters.");
        }
        if (!trimmed.matches("^[A-Za-z0-9._:-]+$")) {
            throw validation("Idempotency-Key", "Idempotency-Key contains unsupported characters.");
        }
        return trimmed;
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw validation("reason", "A refund reason is required.");
        }
        String trimmed = reason.trim();
        if (trimmed.length() > 500) {
            throw validation("reason", "Reason must be at most 500 characters.");
        }
        return trimmed;
    }

    private static String optionalNote(String note) {
        if (note == null || note.isBlank()) {
            return null;
        }
        String trimmed = note.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed;
    }

    private static RefundView requireView(RefundView view) {
        if (view == null) {
            throw new IllegalStateException("Refund operation returned no result.");
        }
        return view;
    }

    private static ApiException validation(String field, String message) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more fields are invalid.",
                List.of(new FieldViolation(field, message)));
    }

    private static ApiException resourceNotFound(String detail) {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found", detail);
    }

    private static ApiException idempotencyReused() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "IDEMPOTENCY_KEY_REUSED",
                "Idempotency key reused",
                "This Idempotency-Key was already used with a different request payload.");
    }

    private static ApiException invalidTransition(String detail) {
        return new ApiException(
                HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", "Invalid state transition", detail);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }

    private record Registration(RefundView view, boolean replay) {}

    private static final class RefundStateMachineStatus {
        private static boolean isTerminal(String status) {
            return RefundEntity.STATUS_COMPLETED.equals(status)
                    || RefundEntity.STATUS_FAILED.equals(status)
                    || RefundEntity.STATUS_CANCELLED.equals(status);
        }

        private RefundStateMachineStatus() {}
    }
}
