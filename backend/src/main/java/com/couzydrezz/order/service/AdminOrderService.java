package com.couzydrezz.order.service;

import com.couzydrezz.auth.api.AuditRecorder;
import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.api.Money;
import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.inventory.api.InventoryService;
import com.couzydrezz.inventory.api.StockLine;
import com.couzydrezz.inventory.api.StockReservationOutcome;
import com.couzydrezz.notification.api.NotificationPort;
import com.couzydrezz.order.dto.AdminCancelOrderRequest;
import com.couzydrezz.order.dto.DeliverOrderRequest;
import com.couzydrezz.order.dto.ShipOrderRequest;
import com.couzydrezz.order.dto.AdminOrderDetailResponse;
import com.couzydrezz.order.dto.AdminOrderSummaryResponse;
import com.couzydrezz.order.dto.CustomerSummaryResponse;
import com.couzydrezz.order.dto.OrderAddressResponse;
import com.couzydrezz.order.dto.OrderItemResponse;
import com.couzydrezz.order.dto.OrderStatusHistoryResponse;
import com.couzydrezz.order.dto.StockMovementResponse;
import com.couzydrezz.order.entity.OrderAddressEntity;
import com.couzydrezz.order.entity.OrderEntity;
import com.couzydrezz.order.entity.OrderItemEntity;
import com.couzydrezz.order.entity.OrderStatusHistoryEntity;
import com.couzydrezz.order.repository.OrderAddressRepository;
import com.couzydrezz.order.repository.OrderItemRepository;
import com.couzydrezz.order.repository.OrderRepository;
import com.couzydrezz.order.repository.OrderStatusHistoryRepository;
import com.couzydrezz.payment.api.PaymentAttemptView;
import com.couzydrezz.payment.api.PaymentService;
import com.couzydrezz.payment.api.PaymentSummaryResponse;
import com.couzydrezz.payment.api.RefundService;
import com.couzydrezz.payment.api.RefundSummaryResponse;
import com.couzydrezz.payment.api.RefundView;
import com.couzydrezz.user.api.AccountSummary;
import com.couzydrezz.user.api.UserAccountService;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Admin order queue, detail, fulfilment (ship/deliver/cancel) and customer support (Sections 7.14, 9.7, 10.6). */
@Service
public class AdminOrderService {

    private static final Set<String> ORDER_STATUSES = new LinkedHashSet<>(List.of(
            OrderEntity.STATUS_AWAITING_PAYMENT,
            OrderEntity.STATUS_PROCESSING,
            OrderEntity.STATUS_SHIPPED,
            OrderEntity.STATUS_DELIVERED,
            OrderEntity.STATUS_CANCELLED));
    private static final Set<String> PAYMENT_METHODS =
            new LinkedHashSet<>(List.of(OrderEntity.PAYMENT_COD, OrderEntity.PAYMENT_ONLINE));
    private static final Set<String> SORTS = new LinkedHashSet<>(List.of("newest", "oldest", "total_desc"));

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderAddressRepository orderAddressRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final PaymentService paymentService;
    private final InventoryService inventoryService;
    private final UserAccountService userAccountService;
    private final OrderStateMachine stateMachine;
    private final RefundService refundService;
    private final AuditRecorder auditRecorder;
    private final NotificationPort notificationPort;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public AdminOrderService(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            OrderAddressRepository orderAddressRepository,
            OrderStatusHistoryRepository historyRepository,
            PaymentService paymentService,
            InventoryService inventoryService,
            UserAccountService userAccountService,
            OrderStateMachine stateMachine,
            RefundService refundService,
            AuditRecorder auditRecorder,
            NotificationPort notificationPort,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.orderAddressRepository = orderAddressRepository;
        this.historyRepository = historyRepository;
        this.paymentService = paymentService;
        this.inventoryService = inventoryService;
        this.userAccountService = userAccountService;
        this.stateMachine = stateMachine;
        this.refundService = refundService;
        this.auditRecorder = auditRecorder;
        this.notificationPort = notificationPort;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /** POST /admin/orders/{orderNumber}/ship: PROCESSING -> SHIPPED with reservation-to-SALE conversion. */
    public AdminOrderDetailResponse ship(
            String orderNumber, ShipOrderRequest request, long actorUserId, String ipAddress, String userAgent) {
        String carrier = requireText(request.carrier(), "carrier", 80);
        String trackingNumber = requireText(request.trackingNumber(), "trackingNumber", 100);
        String trackingUrl = blankToNull(request.trackingUrl());
        if (trackingUrl != null && trackingUrl.length() > 500) {
            throw validation("trackingUrl", "Tracking URL must be at most 500 characters.");
        }
        transactionTemplate.executeWithoutResult(status -> shipTx(
                orderNumber, carrier, trackingNumber, trackingUrl, actorUserId, ipAddress, userAgent));
        return detail(orderNumber);
    }

    private void shipTx(
            String orderNumber,
            String carrier,
            String trackingNumber,
            String trackingUrl,
            long actorUserId,
            String ipAddress,
            String userAgent) {
        OrderEntity order = lockOrder(orderNumber);
        if (OrderEntity.STATUS_SHIPPED.equals(order.getStatus())) {
            boolean same = Objects.equals(order.getCarrier(), carrier)
                    && Objects.equals(order.getTrackingNumber(), trackingNumber)
                    && Objects.equals(order.getTrackingUrl(), trackingUrl);
            if (same) {
                return;
            }
            throw invalidTransition("The order has already been shipped with different tracking details.");
        }
        stateMachine.assertTransition(order.getStatus(), OrderEntity.STATUS_SHIPPED);
        List<StockLine> lines = stockLines(order);
        if (!inventoryService.hasActiveReservationForOrder(order.getId(), lines)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATE_TRANSITION",
                    "Invalid state transition",
                    "The stock reservation for this order has expired or been released; the order cannot be shipped.");
        }
        StockReservationOutcome converted = inventoryService.convertReservationToSale(
                order.getId(), lines, actorUserId, "Shipped order " + order.getOrderNumber());
        if (!converted.success()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATE_TRANSITION",
                    "Invalid state transition",
                    "The stock reservation for this order has expired or been released; the order cannot be shipped.");
        }
        Instant now = clock.instant();
        String fromStatus = order.getStatus();
        order.setStatus(OrderEntity.STATUS_SHIPPED);
        order.setShippedAt(now);
        order.setCarrier(carrier);
        order.setTrackingNumber(trackingNumber);
        order.setTrackingUrl(trackingUrl);
        order.touch(now);
        orderRepository.saveAndFlush(order);
        historyRepository.saveAndFlush(new OrderStatusHistoryEntity(
                order.getId(),
                fromStatus,
                OrderEntity.STATUS_SHIPPED,
                actorUserId,
                "Shipped via " + carrier + " (tracking " + trackingNumber + ")",
                now));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("orderNumber", order.getOrderNumber());
        detail.put("carrier", carrier);
        detail.put("trackingNumber", trackingNumber);
        if (trackingUrl != null) {
            detail.put("trackingUrl", trackingUrl);
        }
        audit(order, actorUserId, "ORDER_SHIPPED", ipAddress, userAgent, detail);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderNumber", order.getOrderNumber());
        payload.put("carrier", carrier);
        payload.put("trackingNumber", trackingNumber);
        if (trackingUrl != null) {
            payload.put("trackingUrl", trackingUrl);
        }
        payload.put("shippedAt", now.toString());
        enqueueOrderEvent(order, "ORDER_SHIPPED", "Your Couzy Drezz order has shipped", payload,
                "ORDER_SHIPPED:" + order.getId());
    }

    /** POST /admin/orders/{orderNumber}/deliver: SHIPPED -> DELIVERED; COD requires codCollected=true. */
    public AdminOrderDetailResponse deliver(
            String orderNumber, DeliverOrderRequest request, long actorUserId, String ipAddress, String userAgent) {
        transactionTemplate.executeWithoutResult(
                status -> deliverTx(orderNumber, request, actorUserId, ipAddress, userAgent));
        return detail(orderNumber);
    }

    private void deliverTx(
            String orderNumber,
            DeliverOrderRequest request,
            long actorUserId,
            String ipAddress,
            String userAgent) {
        OrderEntity order = lockOrder(orderNumber);
        stateMachine.assertTransition(order.getStatus(), OrderEntity.STATUS_DELIVERED);
        Instant now = clock.instant();
        if (OrderEntity.PAYMENT_COD.equals(order.getPaymentMethod())) {
            if (request == null || !Boolean.TRUE.equals(request.codCollected())) {
                throw validation("codCollected", "Confirm that the cash-on-delivery payment was collected before delivering.");
            }
            paymentService.confirmCodPayment(order.getId(), now);
        } else {
            PaymentAttemptView latest = paymentService.findLatestByOrderId(order.getId()).orElse(null);
            if (latest == null || !"PAID".equals(latest.status())) {
                throw invalidTransition("An online order can only be delivered after its payment is PAID.");
            }
        }
        order.setStatus(OrderEntity.STATUS_DELIVERED);
        order.setDeliveredAt(now);
        order.touch(now);
        orderRepository.saveAndFlush(order);
        String reason = OrderEntity.PAYMENT_COD.equals(order.getPaymentMethod())
                ? "Delivered; cash on delivery collected"
                : "Delivered; online payment was already PAID";
        historyRepository.saveAndFlush(new OrderStatusHistoryEntity(
                order.getId(),
                OrderEntity.STATUS_SHIPPED,
                OrderEntity.STATUS_DELIVERED,
                actorUserId,
                reason,
                now));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("orderNumber", order.getOrderNumber());
        detail.put("paymentMethod", order.getPaymentMethod());
        detail.put("codCollected", OrderEntity.PAYMENT_COD.equals(order.getPaymentMethod()));
        audit(order, actorUserId, "ORDER_DELIVERED", ipAddress, userAgent, detail);
    }

    /**
     * POST /admin/orders/{orderNumber}/cancel: allowed from AWAITING_PAYMENT or
     * PROCESSING. Refused COD parcels already SHIPPED are the documented
     * Section 9.7 exception: they are cancelled and the goods come back with
     * RETURN movements.
     */
    public AdminOrderDetailResponse cancel(
            String orderNumber, AdminCancelOrderRequest request, long actorUserId, String ipAddress, String userAgent) {
        String reason = requireText(request.reason(), "reason", 500);
        boolean refusedCod = Boolean.TRUE.equals(request.refusedCod());
        Long[] refundToProcess = new Long[1];
        transactionTemplate.executeWithoutResult(status -> refundToProcess[0] = cancelTx(
                orderNumber, reason, refusedCod, actorUserId, ipAddress, userAgent));
        if (refundToProcess[0] != null) {
            refundService.processApiRefund(refundToProcess[0]);
        }
        return detail(orderNumber);
    }

    private Long cancelTx(
            String orderNumber,
            String reason,
            boolean refusedCodRequested,
            long actorUserId,
            String ipAddress,
            String userAgent) {
        OrderEntity order = lockOrder(orderNumber);
        String fromStatus = order.getStatus();
        boolean cod = OrderEntity.PAYMENT_COD.equals(order.getPaymentMethod());
        boolean shippedCod = OrderEntity.STATUS_SHIPPED.equals(fromStatus) && cod;
        if (refusedCodRequested && !shippedCod) {
            throw invalidTransition("Only a shipped cash-on-delivery order can be cancelled as a refused parcel.");
        }
        boolean refusedCodAfterShipment = refusedCodRequested && shippedCod;
        if (!refusedCodAfterShipment
                && !OrderEntity.STATUS_AWAITING_PAYMENT.equals(fromStatus)
                && !OrderEntity.STATUS_PROCESSING.equals(fromStatus)) {
            stateMachine.assertTransition(fromStatus, OrderEntity.STATUS_CANCELLED);
        }
        Instant now = clock.instant();
        List<StockLine> lines = stockLines(order);
        if (refusedCodAfterShipment) {
            StockReservationOutcome returned = inventoryService.returnForOrder(
                    order.getId(), lines, actorUserId, "Refused COD delivery return for order " + order.getOrderNumber());
            if (!returned.success()) {
                throw invalidTransition("The returned stock movements could not be recorded.");
            }
        } else {
            StockReservationOutcome released = inventoryService.releaseForOrder(
                    order.getId(), lines, "Cancelled by admin for order " + order.getOrderNumber());
            if (!released.success()) {
                throw invalidTransition("The stock reservation for this order could not be released.");
            }
        }
        Long refundId = null;
        if (cod) {
            paymentService.cancelCodPayment(order.getId(), now);
        } else {
            PaymentAttemptView latest = paymentService.findLatestByOrderId(order.getId()).orElse(null);
            if (latest != null && "PAID".equals(latest.status())) {
                RefundView refund = refundService.startRefundForCancelledOrder(
                        latest.id(), "ADMIN", actorUserId, "Order cancelled by admin: " + reason, now);
                refundId = refund.id();
            }
            paymentService.cancelPendingAttempts(order.getId());
        }
        order.setStatus(OrderEntity.STATUS_CANCELLED);
        order.setCancelledAt(now);
        order.setCancellationReason(reason);
        order.touch(now);
        orderRepository.saveAndFlush(order);
        historyRepository.saveAndFlush(new OrderStatusHistoryEntity(
                order.getId(), fromStatus, OrderEntity.STATUS_CANCELLED, actorUserId, reason, now));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("orderNumber", order.getOrderNumber());
        detail.put("reason", reason);
        if (refusedCodAfterShipment) {
            detail.put("refusedCodAfterShipment", true);
        }
        if (refundId != null) {
            detail.put("refundId", refundId);
        }
        audit(order, actorUserId, "ORDER_CANCELLED", ipAddress, userAgent, detail);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderNumber", order.getOrderNumber());
        payload.put("reason", reason);
        payload.put("cancelledAt", now.toString());
        enqueueOrderEvent(order, "ORDER_CANCELLED", "Your Couzy Drezz order was cancelled", payload,
                "ORDER_CANCELLED:" + order.getId());
        return refundId;
    }

    private OrderEntity lockOrder(String orderNumber) {
        return orderRepository
                .findByOrderNumberForUpdate(orderNumber)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Resource not found",
                        "The order does not exist."));
    }

    private List<StockLine> stockLines(OrderEntity order) {
        return orderItemRepository.findByOrderIdOrderByIdAsc(order.getId()).stream()
                .map(item -> new StockLine(item.getVariantId(), item.getQuantity()))
                .toList();
    }

    private void audit(
            OrderEntity order,
            long actorUserId,
            String action,
            String ipAddress,
            String userAgent,
            Map<String, Object> detail) {
        String actorEmail = userAccountService
                .findAccountSummary(actorUserId)
                .map(AccountSummary::email)
                .orElse(null);
        auditRecorder.record(actorUserId, actorEmail, action, "ORDER", order.getId(), ipAddress, userAgent, detail);
    }

    private void enqueueOrderEvent(
            OrderEntity order, String templateCode, String subject, Map<String, Object> payload, String dedupKey) {
        String recipient = userAccountService
                .findAccountSummary(order.getUserId())
                .map(AccountSummary::email)
                .orElse(null);
        notificationPort.enqueueOrderEvent(templateCode, recipient, subject, payload, dedupKey);
    }

    private static String requireText(String raw, String field, int max) {
        if (raw == null || raw.isBlank()) {
            throw validation(field, field + " is required.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > max) {
            throw validation(field, field + " must be at most " + max + " characters.");
        }
        return trimmed;
    }

    private static String blankToNull(String raw) {
        return raw == null || raw.isBlank() ? null : raw.trim();
    }

    private static ApiException invalidTransition(String detail) {
        return new ApiException(
                HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", "Invalid state transition", detail);
    }

    /**
     * Paged queue. Per Section 10.6 the default status is PROCESSING and the
     * default sort is oldest first; status=ALL lists every status.
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminOrderSummaryResponse> list(
            String status,
            String paymentMethod,
            String from,
            String to,
            String q,
            String sort,
            int page,
            int pageSize) {
        validatePaging(page, pageSize);
        String normalizedStatus = normalizeStatus(status);
        String normalizedMethod = normalizePaymentMethod(paymentMethod);
        Sort normalizedSort = normalizeSort(sort);
        Instant fromInstant = parseInstant(from, false, "from");
        Instant toInstant = parseInstant(to, true, "to");
        if (fromInstant != null && toInstant != null && fromInstant.isAfter(toInstant)) {
            throw validation("from", "from must not be after to.");
        }
        String search = q == null || q.isBlank() ? null : q.trim();
        List<Long> matchingUserIds = search == null ? List.of() : userAccountService.findUserIdsByEmailContaining(search);

        Specification<OrderEntity> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (normalizedStatus != null) {
                predicates.add(builder.equal(root.get("status"), normalizedStatus));
            }
            if (normalizedMethod != null) {
                predicates.add(builder.equal(root.get("paymentMethod"), normalizedMethod));
            }
            if (fromInstant != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("placedAt"), fromInstant));
            }
            if (toInstant != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get("placedAt"), toInstant));
            }
            if (search != null) {
                String pattern = "%" + escapeLike(search.toLowerCase(Locale.ROOT)) + "%";
                Predicate orderNumberMatch = builder.like(builder.lower(root.get("orderNumber")), pattern, '!');
                if (matchingUserIds.isEmpty()) {
                    predicates.add(orderNumberMatch);
                } else {
                    predicates.add(builder.or(
                            orderNumberMatch, root.get("userId").in(matchingUserIds)));
                }
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };

        Page<OrderEntity> result =
                orderRepository.findAll(specification, PageRequest.of(page - 1, pageSize, normalizedSort));
        List<OrderEntity> content = result.getContent();
        Map<Long, Integer> quantities = new HashMap<>();
        Map<Long, AccountSummary> customers = Map.of();
        if (!content.isEmpty()) {
            List<Long> orderIds = content.stream().map(OrderEntity::getId).toList();
            for (Object[] row : orderItemRepository.sumQuantitiesByOrderIds(orderIds)) {
                quantities.put((Long) row[0], ((Number) row[1]).intValue());
            }
            List<Long> userIds = content.stream().map(OrderEntity::getUserId).distinct().toList();
            customers = userAccountService.findAccountSummaries(userIds);
        }
        List<AdminOrderSummaryResponse> items = new ArrayList<>();
        for (OrderEntity order : content) {
            AccountSummary account = customers.get(order.getUserId());
            items.add(new AdminOrderSummaryResponse(
                    order.getOrderNumber(),
                    order.getStatus(),
                    order.getPaymentMethod(),
                    order.getCurrency(),
                    Money.format(order.getGrandTotal()),
                    quantities.getOrDefault(order.getId(), 0),
                    order.getPlacedAt(),
                    order.getStockReservedUntil(),
                    order.getUserId(),
                    account == null ? null : account.email(),
                    account == null ? null : (account.firstName() + " " + account.lastName()).trim()));
        }
        return PageResponse.of(items, page, pageSize, result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public AdminOrderDetailResponse detail(String orderNumber) {
        OrderEntity order = orderRepository
                .findByOrderNumber(orderNumber)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Resource not found",
                        "The order does not exist."));
        List<OrderItemEntity> items = orderItemRepository.findByOrderIdOrderByIdAsc(order.getId());
        List<OrderAddressEntity> addresses = orderAddressRepository.findByOrderIdOrderByIdAsc(order.getId());
        List<OrderStatusHistoryEntity> history = historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId());
        List<PaymentSummaryResponse> payments = paymentService.findByOrderId(order.getId()).stream()
                .map(PaymentSummaryResponse::from)
                .toList();
        List<RefundSummaryResponse> refunds = refundService.findRefundsForOrder(order.getId()).stream()
                .map(RefundSummaryResponse::from)
                .toList();
        List<StockMovementResponse> movements = inventoryService.findMovementsForOrder(order.getId()).stream()
                .map(StockMovementResponse::from)
                .toList();
        boolean delivered = OrderEntity.STATUS_DELIVERED.equals(order.getStatus());
        OrderAddressEntity shipping = addresses.stream()
                .filter(address -> OrderAddressEntity.TYPE_SHIPPING.equals(address.getType()))
                .findFirst()
                .orElse(null);
        OrderAddressEntity billing = addresses.stream()
                .filter(address -> OrderAddressEntity.TYPE_BILLING.equals(address.getType()))
                .findFirst()
                .orElse(null);
        AccountSummary account = userAccountService.findAccountSummary(order.getUserId()).orElse(null);
        return new AdminOrderDetailResponse(
                order.getOrderNumber(),
                order.getStatus(),
                order.getPaymentMethod(),
                order.getCurrency(),
                Money.format(order.getSubtotal()),
                Money.format(order.getShippingFee()),
                Money.format(order.getTaxTotal()),
                Money.format(order.getDiscountTotal()),
                Money.format(order.getGrandTotal()),
                order.getPlacedAt(),
                order.getConfirmedAt(),
                order.getShippedAt(),
                order.getDeliveredAt(),
                order.getCancelledAt(),
                order.getCancellationReason(),
                order.getStockReservedUntil(),
                order.getCarrier(),
                order.getTrackingNumber(),
                order.getTrackingUrl(),
                account == null
                        ? new CustomerSummaryResponse(order.getUserId(), null, null, null, null)
                        : CustomerSummaryResponse.from(account),
                shipping == null ? null : OrderAddressResponse.from(shipping),
                billing == null ? null : OrderAddressResponse.from(billing),
                items.stream().map(item -> OrderItemResponse.from(item, delivered)).toList(),
                payments,
                refunds,
                history.stream().map(OrderStatusHistoryResponse::from).toList(),
                movements);
    }

    private static String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return OrderEntity.STATUS_PROCESSING;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if ("ALL".equals(normalized)) {
            return null;
        }
        if (!ORDER_STATUSES.contains(normalized)) {
            throw validation("status", "Status must be ALL or one of " + ORDER_STATUSES + ".");
        }
        return normalized;
    }

    private static String normalizePaymentMethod(String paymentMethod) {
        if (paymentMethod == null || paymentMethod.isBlank() || "ALL".equalsIgnoreCase(paymentMethod.trim())) {
            return null;
        }
        String normalized = paymentMethod.trim().toUpperCase(Locale.ROOT);
        if (!PAYMENT_METHODS.contains(normalized)) {
            throw validation("paymentMethod", "Payment method must be COD or ONLINE.");
        }
        return normalized;
    }

    private static Sort normalizeSort(String sort) {
        String normalized = sort == null || sort.isBlank() ? "oldest" : sort.trim().toLowerCase(Locale.ROOT);
        if (!SORTS.contains(normalized)) {
            throw validation("sort", "Sort must be newest, oldest or total_desc.");
        }
        return switch (normalized) {
            case "newest" -> Sort.by(Sort.Order.desc("placedAt"), Sort.Order.desc("id"));
            case "total_desc" -> Sort.by(
                    Sort.Order.desc("grandTotal"), Sort.Order.desc("placedAt"), Sort.Order.desc("id"));
            default -> Sort.by(Sort.Order.asc("placedAt"), Sort.Order.asc("id"));
        };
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
}

