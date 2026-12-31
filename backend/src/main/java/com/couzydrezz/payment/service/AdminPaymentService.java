package com.couzydrezz.payment.service;

import com.couzydrezz.auth.api.AuditRecorder;
import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.api.Money;
import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.order.api.OrderAdminSnapshot;
import com.couzydrezz.order.api.OrderPaymentPort;
import com.couzydrezz.payment.api.PaymentAttemptView;
import com.couzydrezz.payment.api.PaymentService;
import com.couzydrezz.payment.api.PaymentSummaryResponse;
import com.couzydrezz.payment.api.RefundService;
import com.couzydrezz.payment.api.RefundSummaryResponse;
import com.couzydrezz.payment.api.RefundView;
import com.couzydrezz.payment.dto.AdminOrderSnapshotResponse;
import com.couzydrezz.payment.dto.AdminPaymentDetailResponse;
import com.couzydrezz.payment.dto.AdminPaymentSummaryResponse;
import com.couzydrezz.payment.dto.AdminRefundAuditResponse;
import com.couzydrezz.payment.dto.AdminRefundDetailResponse;
import com.couzydrezz.payment.dto.PaymentEventResponse;
import com.couzydrezz.payment.entity.PaymentEntity;
import com.couzydrezz.payment.repository.PaymentEventRepository;
import com.couzydrezz.payment.repository.PaymentRepository;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin payment monitoring, detail and refund administration (Section 7.15).
 * Stuck attempts are PENDING past the five-minute sweep threshold or
 * REFUND_PENDING for more than 24 hours (Sections 9.5 and 9.8); refund-pending
 * is the REFUND_PENDING status flag the prompt asks the admin list to filter on.
 */
@Service
public class AdminPaymentService {

    private static final Set<String> PAYMENT_STATUSES = new LinkedHashSet<>(List.of(
            PaymentEntity.STATUS_PENDING,
            PaymentEntity.STATUS_PAID,
            PaymentEntity.STATUS_FAILED,
            PaymentEntity.STATUS_CANCELLED,
            PaymentEntity.STATUS_REFUND_PENDING,
            PaymentEntity.STATUS_REFUNDED,
            PaymentEntity.STATUS_CHARGEBACK));
    private static final Duration PENDING_STUCK_AFTER = Duration.ofMinutes(5);
    private static final Duration REFUND_PENDING_STUCK_AFTER = Duration.ofHours(24);

    private final PaymentRepository paymentRepository;
    private final PaymentEventRepository eventRepository;
    private final PaymentService paymentService;
    private final RefundService refundService;
    private final OrderPaymentPort orderPaymentPort;
    private final AuditRecorder auditRecorder;
    private final Clock clock;

    public AdminPaymentService(
            PaymentRepository paymentRepository,
            PaymentEventRepository eventRepository,
            PaymentService paymentService,
            RefundService refundService,
            OrderPaymentPort orderPaymentPort,
            AuditRecorder auditRecorder,
            Clock clock) {
        this.paymentRepository = paymentRepository;
        this.eventRepository = eventRepository;
        this.paymentService = paymentService;
        this.refundService = refundService;
        this.orderPaymentPort = orderPaymentPort;
        this.auditRecorder = auditRecorder;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminPaymentSummaryResponse> list(
            String status,
            String provider,
            String from,
            String to,
            String q,
            Boolean stuck,
            Boolean refundPending,
            int page,
            int pageSize) {
        validatePaging(page, pageSize);
        String normalizedStatus = normalizeStatus(status);
        String normalizedProvider = normalizeProvider(provider);
        Instant fromInstant = parseInstant(from, false, "from");
        Instant toInstant = parseInstant(to, true, "to");
        if (fromInstant != null && toInstant != null && fromInstant.isAfter(toInstant)) {
            throw validation("from", "from must not be after to.");
        }
        String search = q == null || q.isBlank() ? null : q.trim();
        List<Long> orderIds = search == null || search.isEmpty()
                ? List.of()
                : orderPaymentPort.findOrderIdsByNumberContaining(search);
        Instant now = clock.instant();
        Instant pendingCutoff = now.minus(PENDING_STUCK_AFTER);
        Instant refundPendingCutoff = now.minus(REFUND_PENDING_STUCK_AFTER);

        Specification<PaymentEntity> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (normalizedStatus != null) {
                predicates.add(builder.equal(root.get("status"), normalizedStatus));
            }
            if (normalizedProvider != null) {
                predicates.add(builder.equal(root.get("provider"), normalizedProvider));
            }
            if (fromInstant != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("createdAt"), fromInstant));
            }
            if (toInstant != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get("createdAt"), toInstant));
            }
            if (search != null) {
                String pattern = "%" + escapeLike(search.toLowerCase(Locale.ROOT)) + "%";
                Predicate referenceMatch =
                        builder.like(builder.lower(root.get("providerReference")), pattern, '!');
                if (orderIds.isEmpty()) {
                    predicates.add(referenceMatch);
                } else {
                    predicates.add(builder.or(referenceMatch, root.get("orderId").in(orderIds)));
                }
            }
            if (Boolean.TRUE.equals(stuck)) {
                Predicate pendingStuck = builder.and(
                        builder.equal(root.get("status"), PaymentEntity.STATUS_PENDING),
                        builder.lessThanOrEqualTo(root.get("createdAt"), pendingCutoff));
                Predicate refundStuck = builder.and(
                        builder.equal(root.get("status"), PaymentEntity.STATUS_REFUND_PENDING),
                        builder.lessThanOrEqualTo(root.get("updatedAt"), refundPendingCutoff));
                predicates.add(builder.or(pendingStuck, refundStuck));
            }
            if (Boolean.TRUE.equals(refundPending)) {
                predicates.add(builder.equal(root.get("status"), PaymentEntity.STATUS_REFUND_PENDING));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };

        Page<PaymentEntity> result = paymentRepository.findAll(
                specification,
                PageRequest.of(
                        page - 1,
                        pageSize,
                        Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        List<AdminPaymentSummaryResponse> items = result.getContent().stream()
                .map(payment -> toSummary(payment, now, pendingCutoff, refundPendingCutoff))
                .toList();
        return PageResponse.of(items, page, pageSize, result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public AdminPaymentDetailResponse detail(long paymentId) {
        PaymentEntity payment = paymentRepository
                .findById(paymentId)
                .orElseThrow(() -> resourceNotFound("The payment does not exist."));
        Instant now = clock.instant();
        boolean stuck = isStuck(payment, now, now.minus(PENDING_STUCK_AFTER), now.minus(REFUND_PENDING_STUCK_AFTER));
        boolean refundPending = PaymentEntity.STATUS_REFUND_PENDING.equals(payment.getStatus());
        List<RefundView> refundViews = refundService.findRefundsForPayment(paymentId);
        List<PaymentSummaryResponse> attempts = paymentService.findByOrderId(payment.getOrderId()).stream()
                .map(PaymentSummaryResponse::from)
                .toList();
        List<PaymentEventResponse> events = eventRepository.findByPaymentIdOrderByIdAsc(paymentId).stream()
                .map(event -> new PaymentEventResponse(
                        event.getId(),
                        event.getProvider(),
                        event.getProviderEventId(),
                        event.getEventType(),
                        event.isSignatureVerified(),
                        event.getProcessingResult(),
                        event.getPayload(),
                        event.getReceivedAt(),
                        event.getProcessedAt()))
                .toList();
        List<RefundSummaryResponse> refunds =
                refundViews.stream().map(RefundSummaryResponse::from).toList();
        String providerRefundReference = payment.getProviderRefundReference();
        if (providerRefundReference == null) {
            providerRefundReference = refundViews.stream()
                    .map(RefundView::providerReference)
                    .filter(reference -> reference != null && !reference.isBlank())
                    .reduce((first, second) -> second)
                    .orElse(null);
        }
        AdminOrderSnapshotResponse order = orderPaymentPort
                .findOrderSnapshot(payment.getOrderId())
                .map(AdminOrderSnapshotResponse::from)
                .orElse(null);
        return new AdminPaymentDetailResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getProvider(),
                payment.getProviderReference(),
                payment.getStatus(),
                Money.format(payment.getAmount()),
                payment.getCurrency(),
                payment.getMethodDetail(),
                payment.getRedirectUrl(),
                payment.getFailureCode(),
                payment.getFailureMessage(),
                providerRefundReference,
                payment.getPaidAt(),
                payment.getRefundedAt(),
                payment.getCreatedAt(),
                payment.getUpdatedAt(),
                stuck,
                refundPending,
                PaymentEntity.STATUS_CHARGEBACK.equals(payment.getStatus()),
                order,
                attempts,
                events,
                refunds);
    }

    @Transactional(readOnly = true)
    public AdminRefundDetailResponse refundDetail(long refundId) {
        RefundView refund = refundService
                .findById(refundId)
                .orElseThrow(() -> resourceNotFound("The refund does not exist."));
        PaymentSummaryResponse payment = paymentService
                .findById(refund.paymentId())
                .map(PaymentSummaryResponse::from)
                .orElse(null);
        AdminOrderSnapshotResponse order = orderPaymentPort
                .findOrderSnapshot(refund.orderId())
                .map(AdminOrderSnapshotResponse::from)
                .orElse(null);
        List<AdminRefundAuditResponse> history = auditRecorder.findForTarget("REFUND", refundId).stream()
                .map(AdminRefundAuditResponse::from)
                .toList();
        return new AdminRefundDetailResponse(
                RefundSummaryResponse.from(refund), payment, order, history);
    }

    public RefundView requestRefund(
            long paymentId,
            String idempotencyKey,
            BigDecimal amount,
            String reason,
            String note,
            long actorUserId,
            String ipAddress,
            String userAgent,
            String method,
            String path) {
        return refundService.requestAdminRefund(
                paymentId, idempotencyKey, amount, reason, note, actorUserId, ipAddress, userAgent, method, path);
    }

    public RefundView confirmRefund(
            long refundId, String note, long actorUserId, String ipAddress, String userAgent) {
        return refundService.confirmRefund(refundId, note, actorUserId, ipAddress, userAgent);
    }

    public RefundView cancelRefund(
            long refundId, String note, long actorUserId, String ipAddress, String userAgent) {
        return refundService.cancelRefund(refundId, note, actorUserId, ipAddress, userAgent);
    }

    private AdminPaymentSummaryResponse toSummary(
            PaymentEntity payment, Instant now, Instant pendingCutoff, Instant refundPendingCutoff) {
        PaymentAttemptView view = new PaymentAttemptView(
                payment.getId(),
                payment.getOrderId(),
                payment.getProvider(),
                payment.getProviderReference(),
                payment.getStatus(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getMethodDetail(),
                payment.getRedirectUrl(),
                payment.getFailureCode(),
                payment.getFailureMessage(),
                payment.getIdempotencyKey(),
                payment.getIdempotencyRequestHash(),
                payment.getPaidAt(),
                payment.getRefundedAt(),
                payment.getCreatedAt(),
                payment.getUpdatedAt(),
                payment.getVersion());
        Optional<OrderAdminSnapshot> order = orderPaymentPort.findOrderSnapshot(payment.getOrderId());
        return AdminPaymentSummaryResponse.from(
                view,
                order.map(OrderAdminSnapshot::orderNumber).orElse(null),
                order.map(OrderAdminSnapshot::customerEmail).orElse(null),
                isStuck(payment, now, pendingCutoff, refundPendingCutoff),
                PaymentEntity.STATUS_REFUND_PENDING.equals(payment.getStatus()));
    }

    private static boolean isStuck(
            PaymentEntity payment, Instant now, Instant pendingCutoff, Instant refundPendingCutoff) {
        return PaymentMonitoringRules.isStuck(
                payment.getStatus(),
                payment.getCreatedAt(),
                payment.getUpdatedAt(),
                pendingCutoff,
                refundPendingCutoff);
    }

    private static String normalizeStatus(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status.trim())) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!PAYMENT_STATUSES.contains(normalized)) {
            throw validation("status", "Status must be ALL or one of " + PAYMENT_STATUSES + ".");
        }
        return normalized;
    }

    private static String normalizeProvider(String provider) {
        if (provider == null || provider.isBlank() || "ALL".equalsIgnoreCase(provider.trim())) {
            return null;
        }
        String normalized = provider.trim().toUpperCase(Locale.ROOT);
        if (normalized.length() > 30 || !normalized.matches("^[A-Z0-9_]+$")) {
            throw validation("provider", "Provider must be a short uppercase provider key.");
        }
        return normalized;
    }

    private static Instant parseInstant(String raw, boolean endOfDay, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        try {
            if (value.length() == 10 && value.charAt(4) == '-' && value.charAt(7) == '-') {
                LocalDate date = LocalDate.parse(value);
                return endOfDay
                        ? date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1000)
                        : date.atStartOfDay(ZoneOffset.UTC).toInstant();
            }
            return Instant.parse(value);
        } catch (DateTimeParseException exception) {
            throw validation(field, "Date must be an ISO-8601 instant or yyyy-MM-dd.");
        }
    }

    private static void validatePaging(int page, int pageSize) {
        if (page < 1) {
            throw validation("page", "Page must be 1 or greater.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw validation("pageSize", "Page size must be between 1 and 100.");
        }
    }

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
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
}
