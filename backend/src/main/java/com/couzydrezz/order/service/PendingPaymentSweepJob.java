package com.couzydrezz.order.service;

import com.couzydrezz.order.entity.JobRunEntity;
import com.couzydrezz.order.repository.JobRunRepository;
import com.couzydrezz.payment.api.PaymentAttemptView;
import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.api.PaymentService;
import com.couzydrezz.payment.api.PaymentSweepOutcome;
import com.couzydrezz.payment.api.PaymentSweepPort;
import com.couzydrezz.payment.api.RefundService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Pending-payment sweep (Section 9.5). Every five minutes it asks the gateway
 * retrieval path for attempts still PENDING past five minutes, applies the
 * verified result through the payment state machine, and starts the post-commit
 * SYSTEM refund when a late success arrived for a cancelled order. Runs on a
 * single instance with plain {@code @Scheduled}, bounded batches, idempotent
 * transitions, and one {@code job_runs} summary per run.
 */
@Component
public class PendingPaymentSweepJob {

    public static final String JOB_NAME = "pending-payment-sweep";
    public static final int BATCH_SIZE = 50;
    private static final Duration PENDING_AGE = Duration.ofMinutes(5);
    private static final Duration STALE_RUNNING_AGE = Duration.ofMinutes(5);
    private static final Logger log = LoggerFactory.getLogger(PendingPaymentSweepJob.class);

    private final PaymentService paymentService;
    private final PaymentGateway gateway;
    private final PaymentSweepPort sweepPort;
    private final RefundService refundService;
    private final JobRunRepository jobRunRepository;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public PendingPaymentSweepJob(
            PaymentService paymentService,
            PaymentGateway gateway,
            PaymentSweepPort sweepPort,
            RefundService refundService,
            JobRunRepository jobRunRepository,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.paymentService = paymentService;
        this.gateway = gateway;
        this.sweepPort = sweepPort;
        this.refundService = refundService;
        this.jobRunRepository = jobRunRepository;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Scheduled(
            fixedDelayString = "${app.payments.pending-sweep-interval-ms:300000}",
            initialDelayString = "${app.payments.pending-sweep-initial-delay-ms:300000}")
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
            List<PaymentAttemptView> candidates =
                    paymentService.findPendingOlderThan(now.minus(PENDING_AGE), BATCH_SIZE);
            for (PaymentAttemptView attempt : candidates) {
                try {
                    if (attempt.providerReference() == null || attempt.providerReference().isBlank()) {
                        continue;
                    }
                    PaymentGateway.PaymentStatus status = gateway.fetchStatus(attempt.providerReference());
                    PaymentSweepOutcome outcome =
                            sweepPort.applyRetrievedStatus(attempt.id(), status, clock.instant());
                    if (outcome.changed()) {
                        processed++;
                    }
                    if (outcome.systemRefundId() != null) {
                        try {
                            refundService.processApiRefund(outcome.systemRefundId());
                        } catch (RuntimeException exception) {
                            log.warn(
                                    "{} could not process late-success refund {} after commit: {}",
                                    JOB_NAME,
                                    outcome.systemRefundId(),
                                    exception.getMessage());
                        }
                    }
                } catch (RuntimeException exception) {
                    failures++;
                    if (firstError == null) {
                        firstError = attempt.id() + ": " + exception.getMessage();
                    }
                    log.warn("{} failed to sweep payment {}", JOB_NAME, attempt.id(), exception);
                }
            }
        } catch (RuntimeException exception) {
            failures++;
            firstError = exception.getMessage();
            log.error("{} failed while selecting pending payments", JOB_NAME, exception);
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

    public record JobSummary(String jobName, String status, int itemsProcessed, boolean skipped, String errorSummary) {}
}
