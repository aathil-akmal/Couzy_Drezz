package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.json;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.order.service.OrderExpiryJob;
import com.couzydrezz.order.service.PendingPaymentSweepJob;
import com.couzydrezz.order.service.RefundFollowUpJob;
import com.couzydrezz.support.TestSupport;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * Phase 4A scheduled jobs (Sections 9.5, 9.6, 12.5): pending-payment sweep
 * recovers lost webhooks via the fake gateway retrieval path, and the refund
 * follow-up job polls accepted refunds, backstops late-success SYSTEM refunds
 * and reports escalations. Both write idempotent {@code job_runs} summaries.
 */
class Phase4ScheduledJobsIntegrationTest extends AbstractPhase4IntegrationTest {

    @Autowired
    private PendingPaymentSweepJob pendingPaymentSweepJob;

    @Autowired
    private RefundFollowUpJob refundFollowUpJob;

    @Autowired
    private OrderExpiryJob orderExpiryJob;

    private void agePendingPayment(long paymentId, int minutes) {
        jdbcTemplate.update(
                "UPDATE payments SET created_at = DATE_SUB(UTC_TIMESTAMP(6), INTERVAL ? MINUTE) WHERE id = ?",
                minutes,
                paymentId);
    }

    private int retrievalEvents(long paymentId, String result) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment_events WHERE payment_id = ? AND processing_result = ?",
                Integer.class,
                paymentId,
                result);
        return count == null ? 0 : count;
    }

    private int jobRuns(String jobName, String trigger) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM job_runs WHERE job_name = ? AND trigger_source = ?",
                Integer.class,
                jobName,
                trigger);
        return count == null ? 0 : count;
    }

    private Map<String, Object> latestJobRun(String jobName) {
        return jdbcTemplate.queryForMap(
                "SELECT status, items_processed, error_summary, finished_at FROM job_runs "
                        + "WHERE job_name = ? ORDER BY id DESC LIMIT 1",
                jobName);
    }

    private void insertRunningJobRow(String jobName) {
        jdbcTemplate.update(
                "INSERT INTO job_runs (job_name, status, started_at, trigger_source, items_processed) "
                        + "VALUES (?, 'RUNNING', UTC_TIMESTAMP(6), 'TEST', 0)",
                jobName);
    }

    private void deleteRunningJobRows(String jobName) {
        jdbcTemplate.update("DELETE FROM job_runs WHERE job_name = ? AND status = 'RUNNING'", jobName);
    }

    @Test
    void pending_sweep_recovers_a_lost_webhook_through_scripted_fetch_status_and_writes_job_runs() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "900.00", 3);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "sweep-recover");
        long addressId = createAddress(customer.accessToken(), "Sweep Buyer", "0771234567");
        JsonNode placed = placeOnlineOrder(customer.accessToken(), fixture.variantId(), 1, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        long orderRef = orderId(orderNumber);
        long paymentId = placed.get("payment").get("id").asLong();
        String reference = placed.get("payment").get("providerReference").asString();

        // A fresh PENDING attempt is not swept yet.
        PendingPaymentSweepJob.JobSummary freshRun = pendingPaymentSweepJob.run("TEST");
        assertThat(freshRun.status()).isEqualTo("SUCCEEDED");
        assertThat(freshRun.skipped()).isFalse();
        assertThat(paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(getOrder(customer.accessToken(), orderNumber).get("status").asString())
                .isEqualTo("AWAITING_PAYMENT");

        // Age the attempt past five minutes and script the retrieval response as PAID.
        agePendingPayment(paymentId, 10);
        scriptPaymentStatus(admin.accessToken(), reference, "PAID");
        int runsBefore = jobRuns("pending-payment-sweep", "TEST");
        PendingPaymentSweepJob.JobSummary summary = pendingPaymentSweepJob.run("TEST");
        assertThat(summary.jobName()).isEqualTo("pending-payment-sweep");
        assertThat(summary.status()).isEqualTo("SUCCEEDED");
        assertThat(summary.skipped()).isFalse();
        assertThat(summary.errorSummary()).isNull();
        assertThat(summary.itemsProcessed()).isGreaterThanOrEqualTo(1);
        assertThat(jobRuns("pending-payment-sweep", "TEST")).isEqualTo(runsBefore + 1);
        Map<String, Object> runRow = latestJobRun("pending-payment-sweep");
        assertThat(runRow.get("status")).isEqualTo("SUCCEEDED");
        assertThat(((Number) runRow.get("items_processed")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(runRow.get("finished_at")).isNotNull();

        // The lost webhook was recovered: order moved to PROCESSING and payment to PAID.
        assertThat(paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT paid_at IS NOT NULL FROM payments WHERE id = ?", Boolean.class, paymentId))
                .isTrue();
        JsonNode order = getOrder(customer.accessToken(), orderNumber);
        assertThat(order.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(order.get("payment").get("status").asString()).isEqualTo("PAID");
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(1);
        assertThat(movementTypeCount(orderRef, "RELEASE")).isZero();
        assertThat(retrievalEvents(paymentId, "RETRIEVAL_PAID")).isEqualTo(1);

        // A second run is idempotent: the paid attempt is no longer pending and nothing changes.
        PendingPaymentSweepJob.JobSummary secondRun = pendingPaymentSweepJob.run("TEST");
        assertThat(secondRun.status()).isEqualTo("SUCCEEDED");
        assertThat(secondRun.itemsProcessed()).isZero();
        assertThat(paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(retrievalEvents(paymentId, "RETRIEVAL_PAID")).isEqualTo(1);

        // A younger RUNNING row makes the next run skip without writing a summary row.
        insertRunningJobRow("pending-payment-sweep");
        int runsBeforeSkip = jobRuns("pending-payment-sweep", "TEST");
        PendingPaymentSweepJob.JobSummary skipped = pendingPaymentSweepJob.run("TEST");
        assertThat(skipped.skipped()).isTrue();
        assertThat(skipped.status()).isEqualTo("SKIPPED");
        assertThat(skipped.itemsProcessed()).isZero();
        assertThat(jobRuns("pending-payment-sweep", "TEST")).isEqualTo(runsBeforeSkip);
        deleteRunningJobRows("pending-payment-sweep");
    }

    @Test
    void pending_sweep_handles_failed_cancelled_unknown_and_late_success_system_refunds() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "850.00", 8);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "sweep-outcomes");
        String token = customer.accessToken();
        long addressId = createAddress(token, "Sweep Outcomes", "0771234567");

        // Failed retrieval keeps the order awaiting payment and marks the attempt FAILED.
        JsonNode failedPlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String failedNumber = failedPlaced.get("orderNumber").asString();
        long failedPaymentId = failedPlaced.get("payment").get("id").asLong();
        agePendingPayment(failedPaymentId, 10);
        scriptPaymentStatus(admin.accessToken(), failedPlaced.get("payment").get("providerReference").asString(), "FAILED");

        // Cancelled retrieval cancels the pending payment and the order, releasing the reservation.
        JsonNode cancelledPlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String cancelledNumber = cancelledPlaced.get("orderNumber").asString();
        long cancelledOrderId = orderId(cancelledNumber);
        long cancelledPaymentId = cancelledPlaced.get("payment").get("id").asLong();
        agePendingPayment(cancelledPaymentId, 10);
        scriptPaymentStatus(
                admin.accessToken(), cancelledPlaced.get("payment").get("providerReference").asString(), "CANCELLED");

        // Unknown/PENDING retrieval records one manual-check event and is not counted as processed.
        JsonNode unknownPlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        long unknownPaymentId = unknownPlaced.get("payment").get("id").asLong();
        agePendingPayment(unknownPaymentId, 10);

        PendingPaymentSweepJob.JobSummary summary = pendingPaymentSweepJob.run("TEST");
        assertThat(summary.status()).isEqualTo("SUCCEEDED");
        assertThat(summary.skipped()).isFalse();
        assertThat(summary.itemsProcessed()).isGreaterThanOrEqualTo(2);

        // FAILED outcome.
        assertThat(paymentStatus(failedPaymentId)).isEqualTo("FAILED");
        Map<String, Object> failedRow = jdbcTemplate.queryForMap(
                "SELECT failure_code, failure_message FROM payments WHERE id = ?", failedPaymentId);
        assertThat(failedRow.get("failure_code")).isEqualTo("RETRIEVAL_DECLINED");
        assertThat(String.valueOf(failedRow.get("failure_message"))).contains("gateway retrieval");
        assertThat(getOrder(token, failedNumber).get("status").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(retrievalEvents(failedPaymentId, "RETRIEVAL_FAILED")).isEqualTo(1);

        // CANCELLED outcome.
        assertThat(paymentStatus(cancelledPaymentId)).isEqualTo("CANCELLED");
        JsonNode cancelledOrder = getOrder(token, cancelledNumber);
        assertThat(cancelledOrder.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelledOrder.get("payment").get("status").asString()).isEqualTo("CANCELLED");
        assertThat(movementTypeCount(cancelledOrderId, "RELEASE")).isEqualTo(1);
        assertThat(retrievalEvents(cancelledPaymentId, "RETRIEVAL_CANCELLED_ORDER_CANCELLED")).isEqualTo(1);

        // PENDING/unknown outcome is recorded once even across repeated sweeps.
        assertThat(paymentStatus(unknownPaymentId)).isEqualTo("PENDING");
        assertThat(retrievalEvents(unknownPaymentId, "RETRIEVAL_UNKNOWN_MANUAL_CHECK")).isEqualTo(1);
        PendingPaymentSweepJob.JobSummary secondRun = pendingPaymentSweepJob.run("TEST");
        assertThat(secondRun.status()).isEqualTo("SUCCEEDED");
        assertThat(retrievalEvents(unknownPaymentId, "RETRIEVAL_UNKNOWN_MANUAL_CHECK")).isEqualTo(1);

        // Defensive late-success race: an order is CANCELLED while its attempt is still PENDING
        // (normally webhook path handles this after payment CANCELLED). Retrieval finds PAID,
        // records LATE_SUCCESS_REFUND_REQUIRED and creates/processes the SYSTEM refund.
        JsonNode latePlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String lateNumber = latePlaced.get("orderNumber").asString();
        long lateOrderId = orderId(lateNumber);
        long latePaymentId = latePlaced.get("payment").get("id").asLong();
        String lateReference = latePlaced.get("payment").get("providerReference").asString();
        agePendingPayment(latePaymentId, 10);
        jdbcTemplate.update(
                "UPDATE orders SET status = 'CANCELLED', cancelled_at = UTC_TIMESTAMP(6), "
                        + "cancellation_reason = 'Simulated race before payment cancellation' WHERE id = ?",
                lateOrderId);
        scriptPaymentStatus(admin.accessToken(), lateReference, "PAID");
        PendingPaymentSweepJob.JobSummary lateRun = pendingPaymentSweepJob.run("TEST");
        assertThat(lateRun.status()).isEqualTo("SUCCEEDED");
        assertThat(lateRun.itemsProcessed()).isGreaterThanOrEqualTo(1);
        assertThat(getOrder(token, lateNumber).get("status").asString()).isEqualTo("CANCELLED");
        assertThat(paymentStatus(latePaymentId)).isEqualTo("REFUND_PENDING");
        assertThat(retrievalEvents(latePaymentId, "LATE_SUCCESS_REFUND_REQUIRED")).isEqualTo(1);
        String systemKey = "SYS-" + latePaymentId + "-LATE_SUCCESS";
        long systemRefundId = refundIdByKey(systemKey);
        Map<String, Object> systemRefund = refundRowById(systemRefundId);
        assertThat(systemRefund.get("origin")).isEqualTo("SYSTEM");
        assertThat(systemRefund.get("mode")).isEqualTo("API");
        assertThat(systemRefund.get("requested_by_user_id")).isNull();
        assertThat(systemRefund.get("status")).isEqualTo("PROCESSING");
        assertThat(systemRefund.get("provider_reference")).asString().startsWith("FAKE-RF-");
        assertThat(refundCountForPayment(latePaymentId)).isEqualTo(1);
        assertThat(auditCount("REFUND_REQUESTED", "REFUND", systemRefundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_ACCEPTED", "REFUND", systemRefundId)).isEqualTo(1);
    }

    @Test
    void refund_follow_up_polls_accepted_refunds_backstops_late_success_and_refreshes_requested_refunds()
            throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1300.00", 6);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "follow-up");
        String token = customer.accessToken();
        long addressId = createAddress(token, "Follow Up Buyer", "0771234567");

        // Accepted API refund: PROCESSING/REFUND_PENDING until the fake gateway confirms it.
        JsonNode placed = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        long paymentId = placed.get("payment").get("id").asLong();
        String reference = placed.get("payment").get("providerReference").asString();
        payOnlineViaSimulate(token, placed, "PROCESSING");
        MvcResult cancel = mockMvc.perform(bearer(
                        post("/api/v1/account/orders/" + orderNumber + "/cancel")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(body("reason", "Changed my mind"))),
                        token))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(cancel.getResponse().getStatus()).isEqualTo(200);
        long refundId = refundIdByKey("ORD-" + paymentId + "-CUSTOMER");
        assertThat(refundStatus(refundId)).isEqualTo("PROCESSING");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUND_PENDING");

        // Before provider confirmation the follow-up poll keeps the refund PROCESSING.
        RefundFollowUpJob.JobSummary waitingRun = refundFollowUpJob.run("TEST");
        assertThat(waitingRun.status()).isEqualTo("SUCCEEDED");
        assertThat(waitingRun.skipped()).isFalse();
        assertThat(refundStatus(refundId)).isEqualTo("PROCESSING");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUND_PENDING");

        confirmFakeRefund(admin.accessToken(), reference);
        int runsBefore = jobRuns("refund-follow-up", "TEST");
        RefundFollowUpJob.JobSummary completedRun = refundFollowUpJob.run("TEST");
        assertThat(completedRun.jobName()).isEqualTo("refund-follow-up");
        assertThat(completedRun.status()).isEqualTo("SUCCEEDED");
        assertThat(completedRun.skipped()).isFalse();
        assertThat(completedRun.errorSummary()).isNull();
        assertThat(completedRun.itemsProcessed()).isGreaterThanOrEqualTo(1);
        assertThat(jobRuns("refund-follow-up", "TEST")).isEqualTo(runsBefore + 1);
        Map<String, Object> runRow = latestJobRun("refund-follow-up");
        assertThat(runRow.get("status")).isEqualTo("SUCCEEDED");
        assertThat(((Number) runRow.get("items_processed")).intValue()).isGreaterThanOrEqualTo(1);

        assertThat(refundStatus(refundId)).isEqualTo("COMPLETED");
        Map<String, Object> completedRefund = refundRowById(refundId);
        assertThat(completedRefund.get("provider_status")).isEqualTo("REFUNDED");
        assertThat(completedRefund.get("confirmed_at")).isNotNull();
        assertThat(completedRefund.get("confirmed_by_user_id")).isNull();
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(outboxCount("REFUND_COMPLETED:" + refundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_CONFIRMED", "REFUND", refundId)).isEqualTo(1);
        assertThat(String.valueOf(latestAudit("REFUND_CONFIRMED", "REFUND", refundId).get("detail")))
                .contains("automatic", "REFUNDED");

        // Backstop: a LATE_SUCCESS_REFUND_REQUIRED event with no refund row gets a SYSTEM refund.
        JsonNode latePlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String lateNumber = latePlaced.get("orderNumber").asString();
        long latePaymentId = latePlaced.get("payment").get("id").asLong();
        String lateReference = latePlaced.get("payment").get("providerReference").asString();
        long lateOrderRef = orderId(lateNumber);
        expireHoldInDatabase(lateNumber);
        orderExpiryJob.run("TEST");
        assertThat(getOrder(token, lateNumber).get("status").asString()).isEqualTo("CANCELLED");
        postSignedWebhook("fake", signedNotification(lateNumber, lateReference, "1650.00", "2"));
        assertThat(paymentStatus(latePaymentId)).isEqualTo("REFUND_PENDING");
        long originalSystemRefund = refundIdByKey("SYS-" + latePaymentId + "-LATE_SUCCESS");
        assertThat(originalSystemRefund).isPositive();

        // Simulate the interrupted webhook transaction: refund row missing, payment back at PAID.
        jdbcTemplate.update("DELETE FROM refunds WHERE id = ?", originalSystemRefund);
        jdbcTemplate.update(
                "UPDATE payments SET status = 'PAID', provider_refund_reference = NULL, "
                        + "refunded_at = NULL, updated_at = UTC_TIMESTAMP(6) WHERE id = ?",
                latePaymentId);
        assertThat(refundCountForPayment(latePaymentId)).isZero();
        assertThat(retrievalEvents(latePaymentId, "LATE_SUCCESS_REFUND_REQUIRED")).isEqualTo(1);

        RefundFollowUpJob.JobSummary backstopRun = refundFollowUpJob.run("TEST");
        assertThat(backstopRun.status()).isEqualTo("SUCCEEDED");
        assertThat(backstopRun.errorSummary()).isNull();
        assertThat(backstopRun.itemsProcessed()).isGreaterThanOrEqualTo(1);
        long recreatedSystemRefund = refundIdByKey("SYS-" + latePaymentId + "-LATE_SUCCESS");
        assertThat(recreatedSystemRefund).isNotEqualTo(originalSystemRefund);
        Map<String, Object> recreated = refundRowById(recreatedSystemRefund);
        assertThat(recreated.get("origin")).isEqualTo("SYSTEM");
        assertThat(recreated.get("requested_by_user_id")).isNull();
        assertThat(recreated.get("status")).isEqualTo("PROCESSING");
        assertThat(recreated.get("provider_reference")).asString().startsWith("FAKE-RF-");
        assertThat(paymentStatus(latePaymentId)).isEqualTo("REFUND_PENDING");
        assertThat(auditCount("REFUND_REQUESTED", "REFUND", recreatedSystemRefund)).isEqualTo(1);
        assertThat(auditCount("REFUND_ACCEPTED", "REFUND", recreatedSystemRefund)).isEqualTo(1);
        assertThat(getOrder(token, lateNumber).get("status").asString()).isEqualTo("CANCELLED");

        // A REQUESTED API refund left behind is re-invoked idempotently and moves to PROCESSING.
        JsonNode requestedPlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String requestedNumber = requestedPlaced.get("orderNumber").asString();
        long requestedPaymentId = requestedPlaced.get("payment").get("id").asLong();
        payOnlineViaSimulate(token, requestedPlaced, "PROCESSING");
        mockMvc.perform(bearer(
                        post("/api/v1/account/orders/" + requestedNumber + "/cancel")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(body("reason", "Requested state simulation"))),
                        token))
                .andExpect(status().isOk());
        long requestedRefundId = refundIdByKey("ORD-" + requestedPaymentId + "-CUSTOMER");
        jdbcTemplate.update(
                "UPDATE refunds SET status = 'REQUESTED', provider_reference = NULL, provider_status = NULL "
                        + "WHERE id = ?",
                requestedRefundId);
        RefundFollowUpJob.JobSummary requestedRun = refundFollowUpJob.run("TEST");
        assertThat(requestedRun.status()).isEqualTo("SUCCEEDED");
        assertThat(requestedRun.errorSummary()).isNull();
        Map<String, Object> refreshed = refundRowById(requestedRefundId);
        assertThat(refreshed.get("status")).isEqualTo("PROCESSING");
        assertThat(refreshed.get("provider_reference")).asString().startsWith("FAKE-RF-");
        assertThat(paymentStatus(requestedPaymentId)).isEqualTo("REFUND_PENDING");

        // A younger RUNNING row makes the next run skip without writing a summary row.
        insertRunningJobRow("refund-follow-up");
        int runsBeforeSkip = jobRuns("refund-follow-up", "TEST");
        RefundFollowUpJob.JobSummary skipped = refundFollowUpJob.run("TEST");
        assertThat(skipped.skipped()).isTrue();
        assertThat(skipped.status()).isEqualTo("SKIPPED");
        assertThat(skipped.itemsProcessed()).isZero();
        assertThat(skipped.escalated()).isZero();
        assertThat(jobRuns("refund-follow-up", "TEST")).isEqualTo(runsBeforeSkip);
        deleteRunningJobRows("refund-follow-up");

        // Escalation counts: API PROCESSING older than 24h and MANUAL_PENDING older than 48h.
        jdbcTemplate.update(
                "UPDATE refunds SET created_at = DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 25 HOUR) WHERE id = ?",
                recreatedSystemRefund);
        jdbcTemplate.update(
                "UPDATE refunds SET mode = 'MANUAL', status = 'MANUAL_PENDING', provider_reference = NULL, "
                        + "provider_status = NULL, created_at = DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 49 HOUR) "
                        + "WHERE id = ?",
                requestedRefundId);
        RefundFollowUpJob.JobSummary escalationRun = refundFollowUpJob.run("TEST");
        assertThat(escalationRun.status()).isEqualTo("SUCCEEDED");
        assertThat(escalationRun.errorSummary()).isNull();
        assertThat(escalationRun.escalated()).isGreaterThanOrEqualTo(2);
        JsonNode agedApiDetail = adminRefund(admin.accessToken(), recreatedSystemRefund);
        assertThat(agedApiDetail.get("refund").get("escalated").asBoolean()).isTrue();
        assertThat(agedApiDetail.get("refund").get("flagged").asBoolean()).isTrue();
        JsonNode agedManualDetail = adminRefund(admin.accessToken(), requestedRefundId);
        assertThat(agedManualDetail.get("refund").get("escalated").asBoolean()).isTrue();
        assertThat(agedManualDetail.get("refund").get("flagged").asBoolean()).isTrue();
    }
}
