package com.couzydrezz.order.service;

import com.couzydrezz.inventory.api.InventoryService;
import com.couzydrezz.inventory.api.StockLine;
import com.couzydrezz.inventory.api.StockReservationOutcome;
import com.couzydrezz.order.api.OrderAdminSnapshot;
import com.couzydrezz.order.api.OrderPaymentContext;
import com.couzydrezz.order.api.OrderPaymentOutcome;
import com.couzydrezz.order.api.OrderPaymentPort;
import com.couzydrezz.order.entity.OrderEntity;
import com.couzydrezz.order.entity.OrderItemEntity;
import com.couzydrezz.order.entity.OrderStatusHistoryEntity;
import com.couzydrezz.order.repository.OrderItemRepository;
import com.couzydrezz.order.repository.OrderRepository;
import com.couzydrezz.order.repository.OrderStatusHistoryRepository;
import com.couzydrezz.user.api.AccountSummary;
import com.couzydrezz.user.api.UserAccountService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter implementing the order side of payment webhook processing. Runs in
 * the payment transaction so event storage, payment change and order transition
 * commit or roll back together.
 */
@Service
public class OrderPaymentPortAdapter implements OrderPaymentPort {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final InventoryService inventoryService;
    private final OrderStateMachine stateMachine;
    private final UserAccountService userAccountService;
    private final Clock clock;

    public OrderPaymentPortAdapter(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            OrderStatusHistoryRepository historyRepository,
            InventoryService inventoryService,
            OrderStateMachine stateMachine,
            UserAccountService userAccountService,
            Clock clock) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.historyRepository = historyRepository;
        this.inventoryService = inventoryService;
        this.stateMachine = stateMachine;
        this.userAccountService = userAccountService;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Optional<OrderPaymentContext> lockOrderForPayment(String orderNumber) {
        if (orderNumber == null || orderNumber.isBlank()) {
            return Optional.empty();
        }
        return orderRepository.findByOrderNumberForUpdate(orderNumber).map(OrderPaymentPortAdapter::toContext);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrderPaymentContext> findOrderPaymentContext(long orderId) {
        return orderRepository.findById(orderId).map(OrderPaymentPortAdapter::toContext);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrderAdminSnapshot> findOrderSnapshot(long orderId) {
        return orderRepository.findById(orderId).map(order -> {
            AccountSummary account = userAccountService.findAccountSummary(order.getUserId()).orElse(null);
            return new OrderAdminSnapshot(
                    order.getId(),
                    order.getOrderNumber(),
                    order.getUserId(),
                    order.getStatus(),
                    order.getPaymentMethod(),
                    order.getCurrency(),
                    order.getGrandTotal(),
                    order.getPlacedAt(),
                    order.getConfirmedAt(),
                    order.getShippedAt(),
                    order.getDeliveredAt(),
                    order.getCancelledAt(),
                    order.getCancellationReason(),
                    account == null ? null : account.email(),
                    account == null ? null : (account.firstName() + " " + account.lastName()).trim());
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> findOrderIdsByNumberContaining(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String escaped = query.trim()
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return orderRepository.findIdsByOrderNumberContaining(escaped);
    }

    @Override
    @Transactional
    public OrderPaymentOutcome recordPaymentSuccess(long orderId, Instant paidAt) {
        OrderEntity order = orderRepository
                .findByIdForUpdate(orderId)
                .orElseThrow(() -> new IllegalStateException("Order disappeared during webhook processing."));
        if (OrderEntity.STATUS_CANCELLED.equals(order.getStatus())) {
            return OrderPaymentOutcome.LATE_SUCCESS_ORDER_CANCELLED;
        }
        if (OrderEntity.STATUS_AWAITING_PAYMENT.equals(order.getStatus())) {
            stateMachine.assertTransition(OrderEntity.STATUS_AWAITING_PAYMENT, OrderEntity.STATUS_PROCESSING);
            order.setStatus(OrderEntity.STATUS_PROCESSING);
            order.setConfirmedAt(paidAt);
            order.touch(clock.instant());
            orderRepository.saveAndFlush(order);
            historyRepository.save(new OrderStatusHistoryEntity(
                    order.getId(),
                    OrderEntity.STATUS_AWAITING_PAYMENT,
                    OrderEntity.STATUS_PROCESSING,
                    null,
                    "Payment confirmed",
                    clock.instant()));
            return OrderPaymentOutcome.TRANSITIONED;
        }
        return OrderPaymentOutcome.UNCHANGED;
    }

    @Override
    @Transactional
    public OrderPaymentOutcome recordPaymentCancelledByGateway(long orderId, Instant occurredAt) {
        OrderEntity order = orderRepository
                .findByIdForUpdate(orderId)
                .orElseThrow(() -> new IllegalStateException("Order disappeared during webhook processing."));
        if (!OrderEntity.STATUS_AWAITING_PAYMENT.equals(order.getStatus())) {
            return OrderPaymentOutcome.UNCHANGED;
        }
        List<OrderItemEntity> items = orderItemRepository.findByOrderIdOrderByIdAsc(order.getId());
        List<StockLine> lines = items.stream()
                .map(item -> new StockLine(item.getVariantId(), item.getQuantity()))
                .toList();
        StockReservationOutcome released = inventoryService.releaseForOrder(
                order.getId(), lines, "Payment cancelled at gateway for order " + order.getOrderNumber());
        if (!released.success()) {
            throw new IllegalStateException("Unable to release reserved stock for order " + order.getOrderNumber());
        }
        stateMachine.assertTransition(OrderEntity.STATUS_AWAITING_PAYMENT, OrderEntity.STATUS_CANCELLED);
        Instant now = clock.instant();
        order.setStatus(OrderEntity.STATUS_CANCELLED);
        order.setCancelledAt(occurredAt == null ? now : occurredAt);
        order.setCancellationReason("Payment cancelled at gateway");
        order.touch(now);
        orderRepository.saveAndFlush(order);
        historyRepository.save(new OrderStatusHistoryEntity(
                order.getId(),
                OrderEntity.STATUS_AWAITING_PAYMENT,
                OrderEntity.STATUS_CANCELLED,
                null,
                "Payment cancelled at gateway",
                now));
        return OrderPaymentOutcome.TRANSITIONED;
    }

    private static OrderPaymentContext toContext(OrderEntity order) {
        return new OrderPaymentContext(
                order.getId(),
                order.getOrderNumber(),
                order.getUserId(),
                order.getStatus(),
                order.getPaymentMethod(),
                order.getGrandTotal(),
                order.getCurrency(),
                order.getStockReservedUntil());
    }
}
