package com.couzydrezz.order.service;

import com.couzydrezz.order.entity.JobRunEntity;
import com.couzydrezz.order.repository.JobRunRepository;
import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.api.RefundService;
import com.couzydrezz.payment.api.RefundView;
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
 * Refund follow-up job (Sections 9.5, 9.6, 9.8 and 12.5). Every 30 minutes it:
 *
 * <ol>
 *   <li>creates the SYSTEM refund for any LATE_SUCCESS_REFUND_REQUIRED event
 *       that somehow has no refund row yet (backstop for an interrupted
 *       webhook transaction) and calls the gateway after commit;
 *   <li>polls the gateway retrieval path for API refunds still REQUESTED or
 *       PROCESSING: REFUNDED completes the refund and marks the payment
 *       REFUNDED, REFUND PROCESSING waits, still REQUESTED re-invokes the
 *       refund API call idempotently;
 *   <li>surfaces escalation flags: API refunds older than 24 hours and
 *       MANUAL_PENDING refunds older than 48 hours (the reconciled threshold
 *       documented in docs/phase-notes/phase-4a.md).
 * </ol>
 *
 * Bounded batches, single instance, plain {@code @Scheduled}, and one
 * {@code job_runs} summary per run.
 */
@Component
public class RefundFollowUpJob {

    public static final String JOB_NAME = "refund-follow-up";
    public static final int BATCH_SIZE = 50;
    private static final Duration STALE_RUNNING_AGE = Duration.ofMinutes(5);
    private static final Duration MANUAL_ESCALATION_AGE = Duration.ofHours(48);
    private static final Logger log = LoggerFactory.getLogger(RefundFollowUpJob.class);

    private final RefundService refundService;
    private final PaymentGateway gateway;
    private final JobRunRepository jobRunRepository;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public RefundFollowUpJob(
            RefundService refundService,
            PaymentGateway gateway,
            JobRunRepository jobRunRepository,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.refundService = refundService;
        this.gateway = gateway;
        this.jobRunRepository = jobRunRepository;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Scheduled(
            fixedDelayString = "${app.payments.refund-follow-up-interval-ms:1800000}",
            initialDelayString = "${app.payments.refund-follow-up-initial-delay-ms:1800000}")
    public void scheduledRun() {
        try {
            JobSummary summary = run("SCHEDULED");
            if (!summary.skipped()) {
                log.info(
                        "{} job finished: status={}, processed={}, escalated={}",
                        JOB_NAME,
                        summary.status(),
                        summary.itemsProcessed(),
                        summary.escalated());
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
            return new JobSummary(JOB_NAME, JobRunEntity.STATUS_SKIPPED, 0, 0, true, null);
        }

        int processed = 0;
        int failures = 0;
        int escalated = 0;
        String firstError = null;

        // 1. Backstop: late-success events with no refund row yet.
        try {
            List<Long> paymentIds = refundService.findUnrefundedLateSuccessPaymentIds(BATCH_SIZE);
            for (Long paymentId : paymentIds) {
                try {
                    RefundView created = transactionTemplate.execute(txStatus -> {
                        Instant txNow = clock.instant();
                        var existing = refundService.findRefundsForPayment(paymentId);
                        if (!existing.isEmpty()) {
                            return null;
                        }
                        return refundService.startSystemRefundForLateSuccess(paymentId, txNow);
                    });
                    if (created != null) {
                        processed++;
                        if ("API".equals(created.mode())
                                && "REQUESTED".equals(created.status())) {
                            refundService.processApiRefund(created.id());
                        }
                    }
                } catch (RuntimeException exception) {
                    failures++;
                    if (firstError == null) {
                        firstError = "late-success payment " + paymentId + ": " + exception.getMessage();
                    }
                    log.warn("{} failed to start SYSTEM refund for payment {}", JOB_NAME, paymentId, exception);
                }
            }
        } catch (RuntimeException exception) {
            failures++;
            firstError = exception.getMessage();
            log.error("{} failed while selecting un-refunded late successes", JOB_NAME, exception);
        }

        // 2. Poll API refunds still REQUESTED / PROCESSING.
        try {
            List<RefundView> candidates = refundService.findFollowUpCandidates(now, BATCH_SIZE);
            for (RefundView refund : candidates) {
                try {
                    if ("REQUESTED".equals(refund.status())) {
                        refundService.processApiRefund(refund.id());
                        processed++;
                        continue;
                    }
                    String providerReference = refund.paymentProviderReference();
                    if (providerReference == null || providerReference.isBlank()) {
                        continue;
                    }
                    PaymentGateway.PaymentStatus status = gateway.fetchStatus(providerReference);
                    refundService.applyGatewayStatus(refund.id(), status, clock.instant());
                    processed++;
                } catch (RuntimeException exception) {
                    failures++;
                    if (firstError == null) {
                        firstError = "refund " + refund.id() + ": " + exception.getMessage();
                    }
                    log.warn("{} failed to follow up refund {}", JOB_NAME, refund.id(), exception);
                }
            }
        } catch (RuntimeException exception) {
            failures++;
            firstError = exception.getMessage();
            log.error("{} failed while selecting refund follow-up candidates", JOB_NAME, exception);
        }

        // 3. Escalation visibility (flag is computed on the admin refund views).
        try {
            List<RefundView> manual =
                    refundService.findManualEscalationCandidates(now, now.minus(MANUAL_ESCALATION_AGE), BATCH_SIZE);
            escalated += manual.size();
            List<RefundView> api = refundService.findFollowUpCandidates(now, BATCH_SIZE);
            escalated += (int) api.stream().filter(RefundView::escalated).count();
        } catch (RuntimeException exception) {
            failures++;
            if (firstError == null) {
                firstError = exception.getMessage();
            }
            log.warn("{} failed to compute escalation flags", JOB_NAME, exception);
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
        return new JobSummary(JOB_NAME, status, processed, escalated, false, failures == 0 ? null : firstError);
    }

    public record JobSummary(
            String jobName, String status, int itemsProcessed, int escalated, boolean skipped, String errorSummary) {}
}
