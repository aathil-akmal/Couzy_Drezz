package com.couzydrezz.order.service;

import com.couzydrezz.auth.api.AuditRecorder;
import com.couzydrezz.cart.api.CartCheckoutPort;
import com.couzydrezz.cart.api.CartLine;
import com.couzydrezz.catalog.api.CatalogVariantLookup;
import com.couzydrezz.catalog.api.VariantDetail;
import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.api.IdempotencyHasher;
import com.couzydrezz.common.api.Money;
import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.config.OrderProperties;
import com.couzydrezz.inventory.api.InventoryService;
import com.couzydrezz.inventory.api.InventorySnapshot;
import com.couzydrezz.inventory.api.StockLine;
import com.couzydrezz.inventory.api.StockReservationOutcome;
import com.couzydrezz.order.dto.CancelOrderRequest;
import com.couzydrezz.order.dto.CheckoutPreviewRequest;
import com.couzydrezz.order.dto.CheckoutPreviewResponse;
import com.couzydrezz.order.dto.CheckoutPreviewResponse.PreviewItem;
import com.couzydrezz.order.dto.OrderAddressResponse;
import com.couzydrezz.order.dto.OrderItemResponse;
import com.couzydrezz.order.dto.OrderResponse;
import com.couzydrezz.order.dto.OrderStatusHistoryResponse;
import com.couzydrezz.order.dto.OrderSummaryResponse;
import com.couzydrezz.order.dto.PaymentRetryResponse;
import com.couzydrezz.order.dto.PlaceOrderRequest;
import com.couzydrezz.order.entity.OrderAddressEntity;
import com.couzydrezz.order.entity.OrderEntity;
import com.couzydrezz.order.entity.OrderItemEntity;
import com.couzydrezz.order.entity.OrderStatusHistoryEntity;
import com.couzydrezz.order.repository.OrderAddressRepository;
import com.couzydrezz.order.repository.OrderItemRepository;
import com.couzydrezz.order.repository.OrderRepository;
import com.couzydrezz.order.repository.OrderStatusHistoryRepository;
import com.couzydrezz.notification.api.NotificationPort;
import com.couzydrezz.order.service.OrderPricingService.PricedLine;
import com.couzydrezz.order.service.OrderPricingService.PricedOrder;
import com.couzydrezz.payment.api.PaymentAttemptCommand;
import com.couzydrezz.payment.api.PaymentAttemptView;
import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.api.PaymentService;
import com.couzydrezz.payment.api.PaymentSummaryResponse;
import com.couzydrezz.payment.api.RefundService;
import com.couzydrezz.payment.api.RefundView;
import com.couzydrezz.user.api.AccountSummary;
import com.couzydrezz.user.api.AddressSnapshot;
import com.couzydrezz.user.api.UserAccountService;
import com.couzydrezz.user.api.UserAddressLookup;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Cart preview, atomic order placement, customer orders, cancellation and
 * payment retry (Sections 6.4-6.6, 7.6, 10.4 and 10.5). Placement and payment
 * retry commit first and call the payment gateway only after commit.
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    public static final String AVAILABILITY_OK = "OK";
    public static final String AVAILABILITY_LOW_STOCK = "LOW_STOCK";
    public static final String AVAILABILITY_INSUFFICIENT_STOCK = "INSUFFICIENT_STOCK";
    public static final String AVAILABILITY_UNAVAILABLE = "UNAVAILABLE";

    private static final List<String> ORDER_STATUSES = List.of(
            OrderEntity.STATUS_AWAITING_PAYMENT,
            OrderEntity.STATUS_PROCESSING,
            OrderEntity.STATUS_SHIPPED,
            OrderEntity.STATUS_DELIVERED,
            OrderEntity.STATUS_CANCELLED);
    private static final int MAX_OPEN_COD_ORDERS = 3;

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderAddressRepository orderAddressRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final CartCheckoutPort cartCheckoutPort;
    private final CatalogVariantLookup catalogVariantLookup;
    private final InventoryService inventoryService;
    private final UserAddressLookup userAddressLookup;
    private final UserAccountService userAccountService;
    private final PaymentService paymentService;
    private final PaymentGateway paymentGateway;
    private final OrderPricingService pricingService;
    private final OrderNumberGenerator orderNumberGenerator;
    private final OrderStateMachine stateMachine;
    private final OrderProperties orderProperties;
    private final RefundService refundService;
    private final AuditRecorder auditRecorder;
    private final NotificationPort notificationPort;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public OrderService(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            OrderAddressRepository orderAddressRepository,
            OrderStatusHistoryRepository historyRepository,
            CartCheckoutPort cartCheckoutPort,
            CatalogVariantLookup catalogVariantLookup,
            InventoryService inventoryService,
            UserAddressLookup userAddressLookup,
            UserAccountService userAccountService,
            PaymentService paymentService,
            PaymentGateway paymentGateway,
            OrderPricingService pricingService,
            OrderNumberGenerator orderNumberGenerator,
            OrderStateMachine stateMachine,
            OrderProperties orderProperties,
            RefundService refundService,
            AuditRecorder auditRecorder,
            NotificationPort notificationPort,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.orderAddressRepository = orderAddressRepository;
        this.historyRepository = historyRepository;
        this.cartCheckoutPort = cartCheckoutPort;
        this.catalogVariantLookup = catalogVariantLookup;
        this.inventoryService = inventoryService;
        this.userAddressLookup = userAddressLookup;
        this.userAccountService = userAccountService;
        this.paymentService = paymentService;
        this.paymentGateway = paymentGateway;
        this.pricingService = pricingService;
        this.orderNumberGenerator = orderNumberGenerator;
        this.stateMachine = stateMachine;
        this.orderProperties = orderProperties;
        this.refundService = refundService;
        this.auditRecorder = auditRecorder;
        this.notificationPort = notificationPort;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * POST /checkout/preview: server-priced summary. Warnings are checkout-blocking issues only;
     * LOW_STOCK is informational and is surfaced per item via availability/availableQuantity.
     */
    @Transactional(readOnly = true)
    public CheckoutPreviewResponse preview(long userId, CheckoutPreviewRequest request) {
        requireOwnedAddress(userId, request.shippingAddressId(), "shipping");
        if (request.billingAddressId() != null && !request.billingAddressId().equals(request.shippingAddressId())) {
            requireOwnedAddress(userId, request.billingAddressId(), "billing");
        }
        List<CartLine> lines = cartCheckoutPort.findLines(userId);
        if (lines.isEmpty()) {
            throw cartEmpty();
        }
        List<Long> variantIds = lines.stream().map(CartLine::variantId).toList();
        Map<Long, VariantDetail> details = catalogVariantLookup.findVariantDetails(variantIds);
        Map<Long, InventorySnapshot> snapshots = inventoryService.findSnapshots(variantIds);
        PricedOrder priced = pricingService.price(
                lines, details, orderProperties.shippingFeeAmount(), orderProperties.currency());
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (CartLine line : lines) {
            quantities.put(line.variantId(), line.quantity());
        }
        List<PreviewItem> items = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        boolean anySellable = false;
        for (PricedLine line : priced.lines()) {
            VariantDetail detail = details.get(line.variantId());
            InventorySnapshot snapshot = snapshots.get(line.variantId());
            int available = snapshot == null ? 0 : snapshot.availableQuantity();
            int threshold = snapshot == null ? 0 : snapshot.lowStockThreshold();
            String availability = availabilityFor(detail, line.quantity(), available, threshold);
            String lineName = lineName(detail, line.variantId());
            if (detail != null && detail.sellable()) {
                anySellable = true;
            } else {
                warnings.add(lineName + " is no longer available. Remove it from your cart before checkout.");
            }
            if (AVAILABILITY_INSUFFICIENT_STOCK.equals(availability)) {
                warnings.add("Only " + Math.max(available, 0) + " units of " + lineName + " are available.");
            }
            items.add(new PreviewItem(
                    line.variantId(),
                    detail == null ? 0L : detail.productId(),
                    detail == null ? "Unavailable product" : detail.productName(),
                    detail == null ? "" : detail.productSlug(),
                    detail == null ? "" : detail.variantSku(),
                    detail == null ? "" : detail.colorName(),
                    detail == null ? "" : detail.sizeLabel(),
                    detail == null ? null : detail.imageUrl(),
                    Money.format(line.unitPrice()),
                    line.quantity(),
                    Money.format(line.lineTotal()),
                    availability,
                    Math.max(available, 0)));
        }
        if (!anySellable) {
            throw cartEmpty();
        }
        return new CheckoutPreviewResponse(
                items,
                Money.format(priced.subtotal()),
                Money.format(priced.shippingFee()),
                Money.format(priced.taxTotal()),
                Money.format(priced.discountTotal()),
                Money.format(priced.grandTotal()),
                priced.currency(),
                warnings);
    }

    /**
     * POST /account/orders. Idempotency is checked after locking the user row so
     * parallel retries with the same key observe one committed order.
     */
    public OrderResponse placeOrder(
            long userId, PlaceOrderRequest request, String idempotencyKey, String method, String path) {
        String key = requireIdempotencyKey(idempotencyKey, 64);
        Map<String, Object> canonical = new LinkedHashMap<>();
        canonical.put("shippingAddressId", request.shippingAddressId());
        canonical.put("billingAddressId", request.billingAddressId());
        canonical.put("paymentMethod", request.paymentMethod().toUpperCase(Locale.ROOT));
        String requestHash = IdempotencyHasher.hash(method, path, canonical);

        PlacementTxResult result = transactionTemplate.execute(status -> placeOrderInTransaction(userId, request, key, requestHash));
        if (result == null) {
            throw new IllegalStateException("Order placement returned no result.");
        }
        if (result.createRedirect() && result.latestPayment() != null) {
            ensureGatewayRedirect(result.orderNumber(), result.latestPayment());
        }
        return loadCustomerOrder(userId, result.orderNumber());
    }

    private PlacementTxResult placeOrderInTransaction(
            long userId, PlaceOrderRequest request, String idempotencyKey, String requestHash) {
        if (!userAccountService.lockActiveUser(userId)) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "Invalid token", "The account is not active.");
        }
        Optional<OrderEntity> existing = orderRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        if (existing.isPresent()) {
            OrderEntity order = existing.get();
            if (!Objects.equals(order.getIdempotencyRequestHash(), requestHash)) {
                throw idempotencyReused();
            }
            PaymentAttemptView latest = paymentService.findLatestByOrderId(order.getId()).orElse(null);
            boolean createRedirect = needsRedirect(order, latest);
            return new PlacementTxResult(order.getOrderNumber(), latest, createRedirect);
        }

        String shippingId = String.valueOf(request.shippingAddressId());
        AddressSnapshot shipping = userAddressLookup
                .findAddressForUser(userId, request.shippingAddressId())
                .orElseThrow(() -> resourceNotFound("The shipping address does not exist."));
        AddressSnapshot billing = shipping;
        if (request.billingAddressId() != null
                && !request.billingAddressId().equals(request.shippingAddressId())) {
            billing = userAddressLookup
                    .findAddressForUser(userId, request.billingAddressId())
                    .orElseThrow(() -> resourceNotFound("The billing address does not exist."));
        }

        List<CartLine> lines = cartCheckoutPort.findLines(userId);
        if (lines.isEmpty()) {
            throw cartEmpty();
        }
        List<Long> variantIds = lines.stream().map(CartLine::variantId).toList();
        Map<Long, VariantDetail> details = catalogVariantLookup.findVariantDetails(variantIds);
        boolean anySellable = lines.stream()
                .anyMatch(line -> details.containsKey(line.variantId()) && details.get(line.variantId()).sellable());
        if (!anySellable) {
            throw cartEmpty();
        }
        for (CartLine line : lines) {
            VariantDetail detail = details.get(line.variantId());
            if (detail == null || !detail.sellable()) {
                throw insufficientStock(detail, line.variantId(), 0, line.quantity());
            }
        }
        PricedOrder priced = pricingService.price(
                lines, details, orderProperties.shippingFeeAmount(), orderProperties.currency());
        String paymentMethod = request.paymentMethod().toUpperCase(Locale.ROOT);
        if (OrderEntity.PAYMENT_COD.equals(paymentMethod)) {
            long openCodOrders = orderRepository.countByUserIdAndPaymentMethodAndStatusNotIn(
                    userId,
                    OrderEntity.PAYMENT_COD,
                    List.of(OrderEntity.STATUS_DELIVERED, OrderEntity.STATUS_CANCELLED));
            if (openCodOrders >= MAX_OPEN_COD_ORDERS) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "TOO_MANY_OPEN_COD_ORDERS",
                        "Too many open cash-on-delivery orders",
                        "You can have at most three open cash-on-delivery orders. Cancel or wait for delivery before placing another.");
            }
        }
        Instant now = clock.instant();
        boolean cod = OrderEntity.PAYMENT_COD.equals(paymentMethod);
        String status = cod ? OrderEntity.STATUS_PROCESSING : OrderEntity.STATUS_AWAITING_PAYMENT;
        Instant stockReservedUntil = cod ? null : now.plus(orderProperties.stockReservationTtl());
        Instant confirmedAt = cod ? now : null;
        String orderNumber = generateUniqueOrderNumber();

        OrderEntity order = new OrderEntity(
                orderNumber,
                userId,
                status,
                paymentMethod,
                priced.currency(),
                priced.subtotal(),
                priced.shippingFee(),
                priced.taxTotal(),
                priced.discountTotal(),
                priced.grandTotal(),
                idempotencyKey,
                requestHash,
                stockReservedUntil,
                now,
                confirmedAt,
                now);
        OrderEntity savedOrder = orderRepository.saveAndFlush(order);

        List<OrderItemEntity> items = new ArrayList<>();
        Map<Long, Integer> quantityByVariant = new LinkedHashMap<>();
        for (PricedLine line : priced.lines()) {
            VariantDetail detail = details.get(line.variantId());
            quantityByVariant.put(line.variantId(), line.quantity());
            items.add(new OrderItemEntity(
                    savedOrder.getId(),
                    line.variantId(),
                    detail.productName(),
                    detail.productSlug(),
                    detail.variantSku(),
                    detail.colorName(),
                    detail.sizeLabel(),
                    detail.imageUrl(),
                    line.unitPrice(),
                    line.quantity(),
                    line.lineTotal()));
        }
        orderItemRepository.saveAllAndFlush(items);

        List<OrderAddressEntity> addresses = new ArrayList<>();
        addresses.add(toOrderAddress(savedOrder.getId(), OrderAddressEntity.TYPE_SHIPPING, shipping, now));
        if (addressesDiffer(shipping, billing)) {
            addresses.add(toOrderAddress(savedOrder.getId(), OrderAddressEntity.TYPE_BILLING, billing, now));
        }
        orderAddressRepository.saveAllAndFlush(addresses);

        historyRepository.saveAndFlush(new OrderStatusHistoryEntity(
                savedOrder.getId(),
                null,
                status,
                userId,
                cod ? "Order placed (cash on delivery)" : "Order placed (awaiting online payment)",
                now));

        List<StockLine> stockLines = priced.lines().stream()
                .map(line -> new StockLine(line.variantId(), line.quantity()))
                .toList();
        StockReservationOutcome reserved =
                inventoryService.reserveForOrder(savedOrder.getId(), stockLines, "Reservation for order " + orderNumber);
        if (!reserved.success()) {
            long failedVariantId = reserved.failedVariantId() == null ? 0L : reserved.failedVariantId();
            VariantDetail failedDetail = details.get(failedVariantId);
            int requested = quantityByVariant.getOrDefault(failedVariantId, 1);
            throw insufficientStock(failedDetail, failedVariantId, reserved.availableQuantity(), requested);
        }

        PaymentAttemptView attempt = paymentService.createAttempt(new PaymentAttemptCommand(
                savedOrder.getId(),
                priced.grandTotal(),
                priced.currency(),
                paymentMethod,
                "ORDER-" + savedOrder.getId(),
                requestHash));
        cartCheckoutPort.clear(userId);

        Map<String, Object> placedPayload = new LinkedHashMap<>();
        placedPayload.put("orderNumber", orderNumber);
        placedPayload.put("paymentMethod", paymentMethod);
        placedPayload.put("grandTotal", Money.format(priced.grandTotal()));
        placedPayload.put("currency", priced.currency());
        placedPayload.put("placedAt", now.toString());
        String recipient = userAccountService
                .findAccountSummary(userId)
                .map(AccountSummary::email)
                .orElse(null);
        notificationPort.enqueueOrderEvent(
                "ORDER_PLACED",
                recipient,
                "Order " + orderNumber + " placed",
                placedPayload,
                "ORDER_PLACED:" + savedOrder.getId());

        boolean createRedirect = needsRedirect(savedOrder, attempt);
        return new PlacementTxResult(orderNumber, attempt, createRedirect);
    }

    /** GET /account/orders: the caller's own order history with validated filters. */
    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> listCustomerOrders(long userId, String status, int page, int pageSize) {
        validatePaging(page, pageSize);
        String normalizedStatus = normalizeOptionalStatus(status);
        Pageable pageable = PageRequest.of(
                page - 1,
                pageSize,
                Sort.by(Sort.Order.desc("placedAt"), Sort.Order.desc("id")));
        Page<OrderEntity> result = normalizedStatus == null
                ? orderRepository.findByUserId(userId, pageable)
                : orderRepository.findByUserIdAndStatus(userId, normalizedStatus, pageable);
        List<OrderSummaryResponse> summaries = new ArrayList<>();
        for (OrderEntity order : result.getContent()) {
            int totalQuantity = orderItemRepository.findByOrderIdOrderByIdAsc(order.getId()).stream()
                    .mapToInt(OrderItemEntity::getQuantity)
                    .sum();
            String paymentStatus = paymentService
                    .findLatestByOrderId(order.getId())
                    .map(PaymentAttemptView::status)
                    .orElse(null);
            summaries.add(new OrderSummaryResponse(
                    order.getOrderNumber(),
                    order.getStatus(),
                    order.getPaymentMethod(),
                    order.getCurrency(),
                    Money.format(order.getGrandTotal()),
                    totalQuantity,
                    order.getPlacedAt(),
                    order.getStockReservedUntil(),
                    paymentStatus));
        }
        return PageResponse.of(summaries, page, pageSize, result.getTotalElements());
    }

    /** GET /account/orders/{orderNumber}: ownership-scoped detail; foreign orders return 404. */
    @Transactional(readOnly = true)
    public OrderResponse getCustomerOrder(long userId, String orderNumber) {
        return loadCustomerOrder(userId, orderNumber);
    }

    /** POST /account/orders/{orderNumber}/cancel: allowed before shipment with stock release and refund when paid. */
    public OrderResponse cancelOrder(long userId, String orderNumber, CancelOrderRequest request) {
        return cancelOrder(userId, orderNumber, request, null, null);
    }

    public OrderResponse cancelOrder(
            long userId, String orderNumber, CancelOrderRequest request, String ipAddress, String userAgent) {
        Long[] refundToProcess = new Long[1];
        transactionTemplate.executeWithoutResult(status -> refundToProcess[0] =
                cancelOrderTx(userId, orderNumber, request, ipAddress, userAgent));
        if (refundToProcess[0] != null) {
            refundService.processApiRefund(refundToProcess[0]);
        }
        return loadCustomerOrder(userId, orderNumber);
    }

    private Long cancelOrderTx(
            long userId,
            String orderNumber,
            CancelOrderRequest request,
            String ipAddress,
            String userAgent) {
        OrderEntity order = orderRepository
                .findByOrderNumberForUpdate(orderNumber)
                .filter(found -> found.getUserId().equals(userId))
                .orElseThrow(() -> resourceNotFound("The order does not exist."));
        String fromStatus = order.getStatus();
        boolean online = OrderEntity.PAYMENT_ONLINE.equals(order.getPaymentMethod());
        PaymentAttemptView latest = paymentService.findLatestByOrderId(order.getId()).orElse(null);
        boolean paidOnline = online && latest != null && PaymentAttemptViewStatus.PAID.equals(latest.status());
        if (!OrderEntity.STATUS_AWAITING_PAYMENT.equals(fromStatus)
                && !OrderEntity.STATUS_PROCESSING.equals(fromStatus)) {
            stateMachine.assertTransition(fromStatus, OrderEntity.STATUS_CANCELLED);
        }
        if (paidOnline && !OrderEntity.STATUS_PROCESSING.equals(fromStatus)) {
            throw invalidState("A paid online order can only be cancelled while it is PROCESSING.");
        }
        List<OrderItemEntity> items = orderItemRepository.findByOrderIdOrderByIdAsc(order.getId());
        List<StockLine> stockLines = items.stream()
                .map(item -> new StockLine(item.getVariantId(), item.getQuantity()))
                .toList();
        StockReservationOutcome released = inventoryService.releaseForOrder(
                order.getId(), stockLines, "Cancelled by customer for order " + order.getOrderNumber());
        if (!released.success()) {
            throw invalidState("The stock reservation for this order could not be released.");
        }
        Instant now = clock.instant();
        String reason = request != null && request.reason() != null && !request.reason().isBlank()
                ? truncate(request.reason().trim(), 500)
                : "Cancelled by customer";
        Long refundId = null;
        if (paidOnline) {
            RefundView refund = refundService.startRefundForCancelledOrder(
                    latest.id(), "CUSTOMER", userId, "Order cancelled by customer: " + reason, now);
            refundId = refund.id();
        } else {
            paymentService.cancelPendingAttempts(order.getId());
            if (!online) {
                try {
                    paymentService.cancelCodPayment(order.getId(), now);
                } catch (ApiException ignored) {
                    // COD payment row is expected; ignore only when no PENDING payment exists.
                }
            }
        }
        stateMachine.assertTransition(fromStatus, OrderEntity.STATUS_CANCELLED);
        order.setStatus(OrderEntity.STATUS_CANCELLED);
        order.setCancelledAt(now);
        order.setCancellationReason(reason);
        order.touch(now);
        orderRepository.saveAndFlush(order);
        historyRepository.saveAndFlush(new OrderStatusHistoryEntity(
                order.getId(), fromStatus, OrderEntity.STATUS_CANCELLED, userId, reason, now));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("orderNumber", order.getOrderNumber());
        detail.put("reason", reason);
        if (refundId != null) {
            detail.put("refundId", refundId);
        }
        String actorEmail = userAccountService
                .findAccountSummary(userId)
                .map(AccountSummary::email)
                .orElse(null);
        auditRecorder.record(
                userId, actorEmail, "ORDER_CANCELLED", "ORDER", order.getId(), ipAddress, userAgent, detail);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderNumber", order.getOrderNumber());
        payload.put("reason", reason);
        payload.put("cancelledAt", now.toString());
        notificationPort.enqueueOrderEvent(
                "ORDER_CANCELLED",
                actorEmail,
                "Your Couzy Drezz order was cancelled",
                payload,
                "ORDER_CANCELLED:" + order.getId());
        return refundId;
    }
    /** POST /account/orders/{orderNumber}/payments: retry while AWAITING_PAYMENT and hold valid. */
    public PaymentRetryResponse retryPayment(
            long userId, String orderNumber, String idempotencyKey, String method, String path) {
        String headerKey = requireIdempotencyKey(idempotencyKey, 200);
        String requestHash = IdempotencyHasher.hash(method, path, Map.of());
        String paymentKey = IdempotencyHasher.sha256Hex("RETRY:" + userId + ":" + headerKey);

        RetryTxResult result = transactionTemplate.execute(
                status -> retryPaymentInTransaction(userId, orderNumber, paymentKey, requestHash));
        if (result == null) {
            throw new IllegalStateException("Payment retry returned no result.");
        }
        PaymentAttemptView attempt = result.attempt();
        if (result.createRedirect()) {
            attempt = ensureGatewayRedirect(orderNumber, attempt);
        }
        if (!result.replay() && (attempt.redirectUrl() == null || attempt.redirectUrl().isBlank())) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "PAYMENT_PROVIDER_ERROR",
                    "Payment provider error",
                    "The payment provider did not return a checkout redirect. Try again.");
        }
        return new PaymentRetryResponse(result.orderNumber(), result.stockReservedUntil(), PaymentSummaryResponse.from(attempt));
    }

    private RetryTxResult retryPaymentInTransaction(
            long userId, String orderNumber, String paymentKey, String requestHash) {
        OrderEntity order = orderRepository
                .findByOrderNumberForUpdate(orderNumber)
                .filter(found -> found.getUserId().equals(userId))
                .orElseThrow(() -> resourceNotFound("The order does not exist."));
        Optional<PaymentAttemptView> existing = paymentService.findByIdempotencyKey(paymentKey);
        if (existing.isPresent()) {
            PaymentAttemptView attempt = existing.get();
            if (attempt.orderId() != order.getId() || !Objects.equals(attempt.idempotencyRequestHash(), requestHash)) {
                throw idempotencyReused();
            }
            boolean createRedirect = needsRedirect(order, attempt);
            return new RetryTxResult(order.getOrderNumber(), order.getStockReservedUntil(), attempt, true, createRedirect);
        }
        Instant now = clock.instant();
        boolean payable = OrderEntity.PAYMENT_ONLINE.equals(order.getPaymentMethod())
                && OrderEntity.STATUS_AWAITING_PAYMENT.equals(order.getStatus())
                && order.getStockReservedUntil() != null
                && now.isBefore(order.getStockReservedUntil());
        if (!payable) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "ORDER_NOT_PAYABLE",
                    "Order not payable",
                    "Online payment can only be retried while the order is awaiting payment and the reservation hold is still active.");
        }
        paymentService.cancelPendingAttempts(order.getId());
        PaymentAttemptView attempt = paymentService.createAttempt(new PaymentAttemptCommand(
                order.getId(),
                order.getGrandTotal(),
                order.getCurrency(),
                OrderEntity.PAYMENT_ONLINE,
                paymentKey,
                requestHash));
        boolean createRedirect = needsRedirect(order, attempt);
        return new RetryTxResult(order.getOrderNumber(), order.getStockReservedUntil(), attempt, false, createRedirect);
    }

    private OrderResponse loadCustomerOrder(long userId, String orderNumber) {
        OrderEntity order = orderRepository
                .findByOrderNumberAndUserId(orderNumber, userId)
                .orElseThrow(() -> resourceNotFound("The order does not exist."));
        return buildCustomerOrderResponse(order);
    }

    private OrderResponse buildCustomerOrderResponse(OrderEntity order) {
        List<OrderItemEntity> items = orderItemRepository.findByOrderIdOrderByIdAsc(order.getId());
        List<OrderAddressEntity> addresses = orderAddressRepository.findByOrderIdOrderByIdAsc(order.getId());
        List<OrderStatusHistoryEntity> history = historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId());
        PaymentAttemptView latestPayment = paymentService.findLatestByOrderId(order.getId()).orElse(null);
        return toOrderResponse(order, items, addresses, history, latestPayment);
    }

    private static OrderResponse toOrderResponse(
            OrderEntity order,
            List<OrderItemEntity> items,
            List<OrderAddressEntity> addresses,
            List<OrderStatusHistoryEntity> history,
            PaymentAttemptView latestPayment) {
        boolean delivered = OrderEntity.STATUS_DELIVERED.equals(order.getStatus());
        OrderAddressEntity shipping = addresses.stream()
                .filter(address -> OrderAddressEntity.TYPE_SHIPPING.equals(address.getType()))
                .findFirst()
                .orElse(null);
        OrderAddressEntity billing = addresses.stream()
                .filter(address -> OrderAddressEntity.TYPE_BILLING.equals(address.getType()))
                .findFirst()
                .orElse(null);
        return new OrderResponse(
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
                shipping == null ? null : OrderAddressResponse.from(shipping),
                billing == null ? null : OrderAddressResponse.from(billing),
                items.stream().map(item -> OrderItemResponse.from(item, delivered)).toList(),
                history.stream().map(OrderStatusHistoryResponse::from).toList(),
                PaymentSummaryResponse.from(latestPayment));
    }

    private PaymentAttemptView ensureGatewayRedirect(String orderNumber, PaymentAttemptView attempt) {
        if (attempt.redirectUrl() != null && !attempt.redirectUrl().isBlank()) {
            return attempt;
        }
        if (!PaymentAttemptViewStatus.PENDING.equals(attempt.status())) {
            return attempt;
        }
        OrderEntity order = orderRepository
                .findByOrderNumber(orderNumber)
                .orElseThrow(() -> resourceNotFound("The order does not exist."));
        try {
            List<OrderAddressEntity> addresses = orderAddressRepository.findByOrderIdOrderByIdAsc(order.getId());
            OrderAddressEntity shipping = addresses.stream()
                    .filter(address -> OrderAddressEntity.TYPE_SHIPPING.equals(address.getType()))
                    .findFirst()
                    .orElse(null);
            AccountSummary account = userAccountService.findAccountSummary(order.getUserId()).orElse(null);
            String customerName = account == null
                    ? ""
                    : (account.firstName() + " " + account.lastName()).trim();
            String customerEmail = account == null ? "" : account.email();
            String customerPhone = shipping != null
                    ? shipping.getPhone()
                    : account == null ? "" : Objects.toString(account.phone(), "");
            String addressLine = shipping == null
                    ? ""
                    : shipping.getLine1()
                            + (shipping.getLine2() == null || shipping.getLine2().isBlank()
                                    ? ""
                                    : ", " + shipping.getLine2())
                            + ", " + shipping.getCity()
                            + ", " + shipping.getDistrict()
                            + ", " + shipping.getProvince()
                            + " " + shipping.getPostalCode()
                            + ", " + shipping.getCountryCode();
            PaymentGateway.PaymentGatewayRequest gatewayRequest = new PaymentGateway.PaymentGatewayRequest(
                    attempt.providerReference(),
                    order.getOrderNumber(),
                    order.getGrandTotal(),
                    order.getCurrency(),
                    "Couzy Drezz order " + order.getOrderNumber(),
                    customerName,
                    customerEmail,
                    customerPhone,
                    addressLine,
                    attempt.idempotencyKey());
            PaymentGateway.PaymentRedirect redirect = paymentGateway.createPayment(gatewayRequest);
            String redirectUrl = redirect == null ? null : redirect.redirectUrl();
            if (redirectUrl != null && !redirectUrl.isBlank()) {
                transactionTemplate.executeWithoutResult(
                        status -> paymentService.updateRedirectUrl(attempt.id(), redirectUrl));
                return paymentService.findById(attempt.id()).orElse(attempt);
            }
        } catch (RuntimeException exception) {
            log.warn("Unable to create payment redirect for order {}: {}", orderNumber, exception.getMessage());
        }
        return attempt;
    }

    private static boolean needsRedirect(OrderEntity order, PaymentAttemptView attempt) {
        if (attempt == null || !OrderEntity.PAYMENT_ONLINE.equals(order.getPaymentMethod())) {
            return false;
        }
        if (!OrderEntity.STATUS_AWAITING_PAYMENT.equals(order.getStatus())) {
            return false;
        }
        if (order.getStockReservedUntil() == null) {
            return false;
        }
        return PaymentAttemptViewStatus.PENDING.equals(attempt.status())
                && (attempt.redirectUrl() == null || attempt.redirectUrl().isBlank());
    }

    private String generateUniqueOrderNumber() {
        for (int attempt = 0; attempt < 8; attempt++) {
            String candidate = orderNumberGenerator.next();
            if (!orderRepository.existsByOrderNumber(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate a unique order number.");
    }

    private static OrderAddressEntity toOrderAddress(
            long orderId, String type, AddressSnapshot snapshot, Instant now) {
        return new OrderAddressEntity(
                orderId,
                type,
                snapshot.recipientName(),
                snapshot.phone(),
                snapshot.line1(),
                snapshot.line2(),
                snapshot.province(),
                snapshot.district(),
                snapshot.city(),
                snapshot.postalCode(),
                snapshot.countryCode(),
                now);
    }

    private static boolean addressesDiffer(AddressSnapshot first, AddressSnapshot second) {
        if (first == null || second == null) {
            return false;
        }
        return !Objects.equals(first.recipientName(), second.recipientName())
                || !Objects.equals(first.phone(), second.phone())
                || !Objects.equals(first.line1(), second.line1())
                || !Objects.equals(first.line2(), second.line2())
                || !Objects.equals(first.province(), second.province())
                || !Objects.equals(first.district(), second.district())
                || !Objects.equals(first.city(), second.city())
                || !Objects.equals(first.postalCode(), second.postalCode())
                || !Objects.equals(first.countryCode(), second.countryCode());
    }

    private AddressSnapshot requireOwnedAddress(long userId, Long addressId, String kind) {
        if (addressId == null) {
            throw resourceNotFound("The " + kind + " address does not exist.");
        }
        return userAddressLookup
                .findAddressForUser(userId, addressId)
                .orElseThrow(() -> resourceNotFound("The " + kind + " address does not exist."));
    }

    private String normalizeOptionalStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!ORDER_STATUSES.contains(normalized)) {
            throw validation("status", "Status must be one of " + ORDER_STATUSES + ".");
        }
        return normalized;
    }

    private static void validatePaging(int page, int pageSize) {
        if (page < 1) {
            throw validation("page", "Page must be 1 or greater.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw validation("pageSize", "Page size must be between 1 and 100.");
        }
    }

    private static String requireIdempotencyKey(String rawKey, int maxLength) {
        if (rawKey == null || rawKey.isBlank()) {
            throw validation("Idempotency-Key", "Idempotency-Key header is required.");
        }
        String trimmed = rawKey.trim();
        if (trimmed.length() > maxLength) {
            throw validation("Idempotency-Key", "Idempotency-Key must be at most " + maxLength + " characters.");
        }
        if (!trimmed.matches("^[A-Za-z0-9._:-]+$")) {
            throw validation("Idempotency-Key", "Idempotency-Key contains unsupported characters.");
        }
        return trimmed;
    }

    private static String availabilityFor(VariantDetail detail, int quantity, int available, int threshold) {
        if (detail == null || !detail.sellable()) {
            return AVAILABILITY_UNAVAILABLE;
        }
        if (quantity > available) {
            return AVAILABILITY_INSUFFICIENT_STOCK;
        }
        if (available <= threshold) {
            return AVAILABILITY_LOW_STOCK;
        }
        return AVAILABILITY_OK;
    }

    private static String lineName(VariantDetail detail, long variantId) {
        if (detail == null) {
            return "Variant #" + variantId;
        }
        return detail.productName() + " (" + detail.colorName() + " / " + detail.sizeLabel() + ")";
    }

    private static ApiException cartEmpty() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "CART_EMPTY",
                "Cart is empty",
                "Your cart is empty or all items are unavailable.");
    }

    private static ApiException insufficientStock(
            VariantDetail detail, long variantId, int available, int requested) {
        int safeAvailable = Math.max(available, 0);
        String name = lineName(detail, variantId);
        String fieldMessage = safeAvailable == 0
                ? "This item is out of stock."
                : "Must be between 1 and " + safeAvailable + ".";
        return new ApiException(
                HttpStatus.CONFLICT,
                "INSUFFICIENT_STOCK",
                "Insufficient stock",
                "Only " + safeAvailable + " units of " + name + " are available.",
                List.of(new FieldViolation("quantity", fieldMessage)));
    }

    private static ApiException invalidState(String detail) {
        return new ApiException(
                HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", "Invalid state transition", detail);
    }

    private static ApiException idempotencyReused() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "IDEMPOTENCY_KEY_REUSED",
                "Idempotency key reused",
                "This Idempotency-Key was already used with a different request payload.");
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

    private static String truncate(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }

    private record PlacementTxResult(String orderNumber, PaymentAttemptView latestPayment, boolean createRedirect) {}

    private record RetryTxResult(
            String orderNumber,
            Instant stockReservedUntil,
            PaymentAttemptView attempt,
            boolean replay,
            boolean createRedirect) {}

    /** Local mirror of payment status constants so order code needs no payment entity import. */
    private static final class PaymentAttemptViewStatus {
        private static final String PENDING = "PENDING";
        private static final String PAID = "PAID";

        private PaymentAttemptViewStatus() {}
    }
}

