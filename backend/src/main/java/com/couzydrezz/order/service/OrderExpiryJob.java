package com.couzydrezz.order.service;

import com.couzydrezz.inventory.api.InventoryService;
import com.couzydrezz.inventory.api.StockLine;
import com.couzydrezz.inventory.api.StockReservationOutcome;
import com.couzydrezz.order.entity.JobRunEntity;
import com.couzydrezz.order.entity.OrderEntity;
import com.couzydrezz.order.entity.OrderItemEntity;
import com.couzydrezz.order.entity.OrderStatusHistoryEntity;
import com.couzydrezz.order.repository.JobRunRepository;
import com.couzydrezz.order.repository.OrderItemRepository;
import com.couzydrezz.order.repository.OrderRepository;
import com.couzydrezz.order.repository.OrderStatusHistoryRepository;
import com.couzydrezz.payment.api.PaymentService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reservation-expiry job (Sections 6.8, 9.5 and 12.5). Runs every 60 seconds
 * as a plain {@code @Scheduled} task (Phase 3 is single-instance; ShedLock is
 * deliberately deferred), processes bounded batches, is idempotent, and writes
 * one {@code job_runs} summary per run. A younger RUNNING row causes the run
 * to be skipped.
 */
@Component
public class OrderExpiryJob {

    public static final String JOB_NAME = "reservation-expiry";
    public static final int BATCH_SIZE = 50;
    private static final Duration STALE_RUNNING_AGE = Duration.ofMinutes(5);
    private static final Logger log = LoggerFactory.getLogger(OrderExpiryJob.class);

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final JobRunRepository jobRunRepository;
    private final InventoryService inventoryService;
    private final PaymentService paymentService;
    private final OrderStateMachine stateMachine;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public OrderExpiryJob(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            OrderStatusHistoryRepository historyRepository,
            JobRunRepository jobRunRepository,
            InventoryService inventoryService,
            PaymentService paymentService,
            OrderStateMachine stateMachine,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.historyRepository = historyRepository;
        this.jobRunRepository = jobRunRepository;
        this.inventoryService = inventoryService;
        this.paymentService = paymentService;
        this.stateMachine = stateMachine;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Scheduled(
            fixedDelayString = "${app.orders.expiry-job-interval-ms:60000}",
            initialDelayString = "${app.orders.expiry-job-initial-delay-ms:60000}")
    public void scheduledRun() {
        try {
            JobSummary summary = run("SCHEDULED");
            if (!summary.skipped()) {
                log.info(
                        "{} job finished: status={}, processed={}",
                        JOB_NAME,
                        summary.status(),
                        summary.itemsProcessed());
            }
        } catch (RuntimeException exception) {
            log.error("{} scheduled run failed", JOB_NAME, exception);
        }
    }

    /** Manual entry point used by tests and the demo; identical behaviour to the schedule. */
    public JobSummary run(String trigger) {
        Instant now = clock.instant();
        Long runningId = transactionTemplate.execute(status -> {
            boolean youngerRunning = jobRunRepository
                    .findFirstByJobNameAndStatusAndStartedAtGreaterThanEqualOrderByStartedAtDesc(
                            JOB_NAME, JobRunEntity.STATUS_RUNNING, now.minus(STALE_RUNNING_AGE))
                    .isPresent();
            if (youngerRunning) {
                return null;
            }
            JobRunEntity jobRun = new JobRunEntity(JOB_NAME, JobRunEntity.STATUS_RUNNING, now, trigger);
            return jobRunRepository.saveAndFlush(jobRun).getId();
        });
        if (runningId == null) {
            return new JobSummary(JOB_NAME, JobRunEntity.STATUS_SKIPPED, 0, true, null);
        }

        int processed = 0;
        int failures = 0;
        String firstError = null;
        try {
            List<OrderEntity> candidates = transactionTemplate.execute(status -> orderRepository
                    .findExpiredAwaitingPayment(now, PageRequest.of(0, BATCH_SIZE)));
            if (candidates != null) {
                for (OrderEntity candidate : candidates) {
                    String orderNumber = candidate.getOrderNumber();
                    try {
                        Boolean cancelled = transactionTemplate.execute(status -> expireOne(orderNumber));
                        if (Boolean.TRUE.equals(cancelled)) {
                            processed++;
                        }
                    } catch (RuntimeException exception) {
                        failures++;
                        if (firstError == null) {
                            firstError = orderNumber + ": " + exception.getMessage();
                        }
                        log.warn("{} failed to expire order {}", JOB_NAME, orderNumber, exception);
                    }
                }
            }
        } catch (RuntimeException exception) {
            failures++;
            firstError = exception.getMessage();
            log.error("{} failed while selecting expired orders", JOB_NAME, exception);
        }

        String finalStatus = failures > 0 ? JobRunEntity.STATUS_FAILED : JobRunEntity.STATUS_SUCCEEDED;
        int finalProcessed = processed;
        String finalError = firstError;
        String status = transactionTemplate.execute(txStatus -> {
            JobRunEntity jobRun = jobRunRepository
                    .findById(runningId)
                    .orElseThrow(() -> new IllegalStateException("Job run row disappeared."));
            jobRun.finish(finalStatus, clock.instant(), finalProcessed, finalError);
            jobRunRepository.saveAndFlush(jobRun);
            return jobRun.getStatus();
        });
        return new JobSummary(JOB_NAME, status, processed, false, failures == 0 ? null : firstError);
    }

    /**
     * Cancels one expired order inside its own transaction. Locks the order row
     * and re-checks status and expiry so a concurrent payment or second job run
     * cannot cancel it twice or release stock twice.
     */
    private boolean expireOne(String orderNumber) {
        OrderEntity order = orderRepository
                .findByOrderNumberForUpdate(orderNumber)
                .orElse(null);
        if (order == null) {
            return false;
        }
        Instant now = clock.instant();
        boolean expired = OrderEntity.STATUS_AWAITING_PAYMENT.equals(order.getStatus())
                && order.getStockReservedUntil() != null
                && !now.isBefore(order.getStockReservedUntil());
        if (!expired) {
            return false;
        }
        List<OrderItemEntity> items = orderItemRepository.findByOrderIdOrderByIdAsc(order.getId());
        List<StockLine> lines = items.stream()
                .map(item -> new StockLine(item.getVariantId(), item.getQuantity()))
                .toList();
        StockReservationOutcome released = inventoryService.releaseForOrder(
                order.getId(), lines, "Reservation expired for order " + order.getOrderNumber());
        if (!released.success()) {
            throw new IllegalStateException(
                    "Unable to release expired stock for order " + order.getOrderNumber());
        }
        paymentService.cancelPendingAttempts(order.getId());
        stateMachine.assertTransition(OrderEntity.STATUS_AWAITING_PAYMENT, OrderEntity.STATUS_CANCELLED);
        order.setStatus(OrderEntity.STATUS_CANCELLED);
        order.setCancelledAt(now);
        order.setCancellationReason("Payment reservation expired");
        order.touch(now);
        orderRepository.saveAndFlush(order);
        historyRepository.saveAndFlush(new OrderStatusHistoryEntity(
                order.getId(),
                OrderEntity.STATUS_AWAITING_PAYMENT,
                OrderEntity.STATUS_CANCELLED,
                null,
                "Payment window expired; reservation released",
                now));
        return true;
    }

    public record JobSummary(String jobName, String status, int itemsProcessed, boolean skipped, String errorSummary) {}
}
