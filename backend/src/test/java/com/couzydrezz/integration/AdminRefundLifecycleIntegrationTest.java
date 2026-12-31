package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.support.TestSupport;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * Phase 4A refund lifecycle against the fake gateway (Sections 7.15, 9.6,
 * 12.3 and 12.5): full-only refunds, idempotency, rejection returning the
 * payment to PAID, fresh-key retry confirmation, timeouts staying
 * REFUND_PENDING and flagged, MANUAL non-card refunds, and chargebacks recorded
 * for admin without automatic refunding.
 */
class AdminRefundLifecycleIntegrationTest extends AbstractPhase4IntegrationTest {

    private record PaidOrder(
            String orderNumber, long orderId, long paymentId, String paymentReference, String amount) {}

    private PaidOrder createPaidOnlineOrder(
            TestSupport.CustomerSession admin, TestSupport.CustomerSession customer, long addressId, VariantFixture fixture)
            throws Exception {
        JsonNode placed = placeOnlineOrder(customer.accessToken(), fixture.variantId(), 1, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        String paymentReference = placed.get("payment").get("providerReference").asString();
        String amount = placed.get("grandTotal").asString();
        payOnlineViaSimulate(customer.accessToken(), placed, "PROCESSING");
        return new PaidOrder(
                orderNumber,
                orderId(orderNumber),
                placed.get("payment").get("id").asLong(),
                paymentReference,
                amount);
    }

    @Test
    void full_refund_is_idempotent_rejected_refund_returns_to_paid_and_fresh_key_retry_reaches_refunded()
            throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1000.00", 3);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "refund-reject");
        long addressId = createAddress(customer.accessToken(), "Refund Buyer", "0771234567");
        PaidOrder order = createPaidOnlineOrder(admin, customer, addressId, fixture);
        assertThat(order.amount()).isEqualTo("1350.00");

        // Payment detail before any refund: order summary, attempts, processed event timeline, no refunds.
        JsonNode detail = adminPayment(admin.accessToken(), order.paymentId());
        assertThat(detail.get("status").asString()).isEqualTo("PAID");
        assertThat(detail.get("stuck").asBoolean()).isFalse();
        assertThat(detail.get("refundPending").asBoolean()).isFalse();
        assertThat(detail.get("chargeback").asBoolean()).isFalse();
        assertThat(detail.get("provider").asString()).isEqualTo("FAKE");
        assertThat(detail.get("order").get("orderNumber").asString()).isEqualTo(order.orderNumber());
        assertThat(detail.get("order").get("customerEmail").asString()).isEqualTo(customer.email());
        assertThat(detail.get("attempts")).hasSize(1);
        assertThat(detail.get("events")).hasSize(1);
        assertThat(detail.get("events").get(0).get("eventType").asString()).isEqualTo("PAYMENT_SUCCESS");
        assertThat(detail.get("events").get(0).get("signatureVerified").asBoolean()).isTrue();
        assertThat(detail.get("events").get(0).get("processingResult").asString()).isEqualTo("APPLIED");
        assertThat(detail.get("refunds")).isEmpty();

        String refundPath = "/api/v1/admin/payments/" + order.paymentId() + "/refunds";
        // Idempotency-Key is required.
        MvcResult missingKey = postAdmin(
                admin.accessToken(),
                refundPath,
                body("reason", "Item arrived damaged", "amount", new BigDecimal("1350.00")));
        assertError(missingKey, 400, "VALIDATION_FAILED");

        // Partial refunds are rejected and leave the payment PAID.
        String partialKey = key("partial-refund");
        MvcResult partial = postAdminWithKey(
                admin.accessToken(),
                refundPath,
                partialKey,
                body("reason", "Item arrived damaged", "amount", new BigDecimal("500.00")));
        assertError(partial, 422, "PARTIAL_REFUND_UNSUPPORTED");
        assertThat(paymentStatus(order.paymentId())).isEqualTo("PAID");
        assertThat(refundCountForPayment(order.paymentId())).isZero();

        // Script a gateway rejection for the first refund attempt.
        scriptRefundOutcome(admin.accessToken(), order.paymentReference(), "REJECTED");
        String firstKey = key("refund-reject");
        Map<String, Object> firstBody = body(
                "reason", "Item arrived damaged", "amount", new BigDecimal("1350.00"), "note", "Customer photo supplied");
        MvcResult firstAttempt = postAdminWithKey(admin.accessToken(), refundPath, firstKey, firstBody);
        assertThat(firstAttempt.getResponse().getStatus()).isEqualTo(202);
        JsonNode failedRefund = parse(firstAttempt);
        assertThat(failedRefund.get("status").asString()).isEqualTo("FAILED");
        assertThat(failedRefund.get("mode").asString()).isEqualTo("API");
        assertThat(failedRefund.get("origin").asString()).isEqualTo("ADMIN");
        assertThat(failedRefund.get("providerStatus").asString()).isEqualTo("REJECTED");
        assertThat(failedRefund.get("amount").asString()).isEqualTo("1350.00");
        assertThat(failedRefund.get("currency").asString()).isEqualTo("LKR");
        assertThat(failedRefund.get("reason").asString()).isEqualTo("Item arrived damaged");
        assertThat(failedRefund.get("note").asString()).isEqualTo("Customer photo supplied");
        assertThat(failedRefund.get("paymentProvider").asString()).isEqualTo("FAKE");
        assertThat(failedRefund.get("paymentProviderReference").asString()).isEqualTo(order.paymentReference());
        assertThat(failedRefund.get("requestedByUserId").asLong()).isEqualTo(admin.userId());
        assertThat(failedRefund.get("flagged").asBoolean()).isFalse();
        assertThat(failedRefund.get("escalated").asBoolean()).isFalse();
        long failedRefundId = failedRefund.get("id").asLong();
        assertThat(paymentStatus(order.paymentId())).isEqualTo("PAID");
        assertThat(refundCountForPayment(order.paymentId())).isEqualTo(1);
        assertThat(auditCount("REFUND_REQUESTED", "REFUND", failedRefundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_REJECTED", "REFUND", failedRefundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_ACCEPTED", "REFUND", failedRefundId)).isZero();
        assertThat(outboxCount("REFUND_COMPLETED:" + failedRefundId)).isZero();

        // Exact replay returns the stored view without new rows or audits.
        MvcResult replay = postAdminWithKey(admin.accessToken(), refundPath, firstKey, firstBody);
        assertThat(replay.getResponse().getStatus()).isEqualTo(202);
        assertThat(parse(replay).get("id").asLong()).isEqualTo(failedRefundId);
        assertThat(refundCountForPayment(order.paymentId())).isEqualTo(1);
        assertThat(auditCount("REFUND_REQUESTED", "REFUND", failedRefundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_REJECTED", "REFUND", failedRefundId)).isEqualTo(1);

        // Reusing the same key with a different payload is a conflict.
        MvcResult reusedReason = postAdminWithKey(
                admin.accessToken(),
                refundPath,
                firstKey,
                body("reason", "A different reason", "amount", new BigDecimal("1350.00"), "note", "Customer photo supplied"));
        assertError(reusedReason, 409, "IDEMPOTENCY_KEY_REUSED");
        MvcResult reusedAmount = postAdminWithKey(
                admin.accessToken(),
                refundPath,
                firstKey,
                body("reason", "Item arrived damaged", "amount", new BigDecimal("1000.00"), "note", "Customer photo supplied"));
        assertError(reusedAmount, 409, "IDEMPOTENCY_KEY_REUSED");
        assertThat(refundCountForPayment(order.paymentId())).isEqualTo(1);

        // A fresh key retries the refund; the fake script was consumed so it is accepted.
        String retryKey = key("refund-retry");
        MvcResult retry = postAdminWithKey(
                admin.accessToken(),
                refundPath,
                retryKey,
                body("reason", "Item arrived damaged", "amount", null, "note", "Retry after rejection"));
        assertThat(retry.getResponse().getStatus()).isEqualTo(202);
        JsonNode acceptedRefund = parse(retry);
        assertThat(acceptedRefund.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(acceptedRefund.get("mode").asString()).isEqualTo("API");
        assertThat(acceptedRefund.get("origin").asString()).isEqualTo("ADMIN");
        assertThat(acceptedRefund.get("providerStatus").asString()).isEqualTo("REFUND REQUESTED");
        assertThat(acceptedRefund.get("providerReference").asString()).startsWith("FAKE-RF-");
        assertThat(acceptedRefund.get("requestedByUserId").asLong()).isEqualTo(admin.userId());
        assertThat(acceptedRefund.get("id").asLong()).isNotEqualTo(failedRefundId);
        long acceptedRefundId = acceptedRefund.get("id").asLong();
        assertThat(paymentStatus(order.paymentId())).isEqualTo("REFUND_PENDING");
        assertThat(refundCountForPayment(order.paymentId())).isEqualTo(2);
        assertThat(auditCount("REFUND_REQUESTED", "REFUND", acceptedRefundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_ACCEPTED", "REFUND", acceptedRefundId)).isEqualTo(1);

        // Admin order detail exposes both refund rows.
        JsonNode adminOrder = adminOrder(admin.accessToken(), order.orderNumber());
        assertThat(adminOrder.get("refunds")).hasSize(2);
        assertThat(adminOrder.get("payments").get(0).get("status").asString()).isEqualTo("REFUND_PENDING");

        // Payment detail now flags refundPending with the event timeline and refunds attached.
        JsonNode pendingDetail = adminPayment(admin.accessToken(), order.paymentId());
        assertThat(pendingDetail.get("status").asString()).isEqualTo("REFUND_PENDING");
        assertThat(pendingDetail.get("refundPending").asBoolean()).isTrue();
        assertThat(pendingDetail.get("stuck").asBoolean()).isFalse();
        assertThat(pendingDetail.get("refunds")).hasSize(2);
        assertThat(pendingDetail.get("events")).hasSize(1);

        // Refund list filters, validation and refund detail history.
        JsonNode failedList = getJson(admin.accessToken(), "/api/v1/admin/refunds?status=FAILED&pageSize=100");
        assertThat(failedList.get("items").toString()).contains("\"id\":" + failedRefundId);
        for (JsonNode item : failedList.get("items")) {
            assertThat(item.get("status").asString()).isEqualTo("FAILED");
        }
        JsonNode apiList = getJson(admin.accessToken(), "/api/v1/admin/refunds?mode=API&status=ALL&pageSize=100");
        assertThat(apiList.get("items").toString()).contains("\"id\":" + failedRefundId);
        assertThat(failedList.get("page").asInt()).isEqualTo(1);
        assertError(
                performJson("GET", "/api/v1/admin/refunds?status=NOPE", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/refunds?mode=OTHER", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/refunds?from=not-a-date", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/refunds?page=0", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/refunds?pageSize=101", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/refunds?from=2026-12-30&to=2026-12-01", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        getJson(admin.accessToken(), "/api/v1/admin/refunds?from=2000-01-01&to=2999-12-31&pageSize=100");

        JsonNode refundDetail = adminRefund(admin.accessToken(), failedRefundId);
        assertThat(refundDetail.get("refund").get("status").asString()).isEqualTo("FAILED");
        assertThat(refundDetail.get("payment").get("status").asString()).isEqualTo("REFUND_PENDING");
        assertThat(refundDetail.get("order").get("orderNumber").asString()).isEqualTo(order.orderNumber());
        assertThat(refundDetail.get("history")).hasSize(2);
        assertThat(refundDetail.get("history").get(0).get("action").asString()).isEqualTo("REFUND_REQUESTED");
        assertThat(refundDetail.get("history").get(1).get("action").asString()).isEqualTo("REFUND_REJECTED");
        assertThat(refundDetail.get("history").get(1).get("actorUserId").asLong()).isEqualTo(admin.userId());
        assertThat(refundDetail.get("history").get(0).get("detail").asString())
                .contains("\"origin\": \"ADMIN\"", "\"paymentId\": " + order.paymentId(), "\"amount\": \"1350.00\"");
        assertError(
                performJson("GET", "/api/v1/admin/refunds/999999999", admin.accessToken(), null, 404),
                404,
                "RESOURCE_NOT_FOUND");
        assertError(
                performJson("GET", "/api/v1/admin/payments/999999999", admin.accessToken(), null, 404),
                404,
                "RESOURCE_NOT_FOUND");

        // Failed refund cannot be confirmed or cancelled.
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/refunds/" + failedRefundId + "/confirm",
                        body("note", "Cannot confirm failed")),
                409,
                "INVALID_STATE_TRANSITION");
        assertError(
                postAdmin(admin.accessToken(), "/api/v1/admin/refunds/" + failedRefundId + "/cancel", body("note", "Nope")),
                409,
                "INVALID_STATE_TRANSITION");

        // Confirming the accepted refund completes it and marks the payment REFUNDED.
        JsonNode confirmed = postAdminOk(
                admin.accessToken(),
                "/api/v1/admin/refunds/" + acceptedRefundId + "/confirm",
                body("note", "Refunded to card"));
        assertThat(confirmed.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(confirmed.get("providerStatus").asString()).isEqualTo("CONFIRMED");
        assertThat(confirmed.get("note").asString()).isEqualTo("Refunded to card");
        assertThat(confirmed.get("confirmedByUserId").asLong()).isEqualTo(admin.userId());
        assertThat(confirmed.get("confirmedAt").isNull()).isFalse();
        assertThat(paymentStatus(order.paymentId())).isEqualTo("REFUNDED");
        Map<String, Object> refundRow = refundRowById(acceptedRefundId);
        assertThat(refundRow.get("confirmed_by_user_id")).isEqualTo(admin.userId());
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT provider_refund_reference FROM payments WHERE id = ?",
                        String.class,
                        order.paymentId()))
                .isEqualTo(acceptedRefund.get("providerReference").asString());
        assertThat(auditCount("REFUND_CONFIRMED", "REFUND", acceptedRefundId)).isEqualTo(1);
        String completedDedup = "REFUND_COMPLETED:" + acceptedRefundId;
        assertThat(outboxCount(completedDedup)).isEqualTo(1);
        Map<String, Object> completedOutbox = outboxRow(completedDedup);
        assertThat(completedOutbox.get("template_code")).isEqualTo("REFUND_COMPLETED");
        assertThat(completedOutbox.get("recipient")).isEqualTo(customer.email());
        assertThat(String.valueOf(completedOutbox.get("payload")))
                .contains(order.orderNumber(), "1350.00", "LKR")
                .doesNotContain("secret", "password", "token", "md5sig");

        JsonNode refundedDetail = adminPayment(admin.accessToken(), order.paymentId());
        assertThat(refundedDetail.get("status").asString()).isEqualTo("REFUNDED");
        assertThat(refundedDetail.get("refundPending").asBoolean()).isFalse();
        assertThat(refundedDetail.get("refundedAt").isNull()).isFalse();
        assertThat(refundedDetail.get("providerRefundReference").asString())
                .isEqualTo(acceptedRefund.get("providerReference").asString());
        assertThat(refundedDetail.get("order").get("status").asString()).isEqualTo("PROCESSING");

        // Duplicate confirmation is a conflict and applies nothing further; terminal refund cannot be cancelled.
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/refunds/" + acceptedRefundId + "/confirm",
                        body("note", "Duplicate confirm")),
                409,
                "INVALID_STATE_TRANSITION");
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/refunds/" + acceptedRefundId + "/cancel",
                        body("note", "Too late")),
                409,
                "INVALID_STATE_TRANSITION");
        assertThat(auditCount("REFUND_CONFIRMED", "REFUND", acceptedRefundId)).isEqualTo(1);
        assertThat(outboxCount(completedDedup)).isEqualTo(1);
        assertError(
                postAdmin(admin.accessToken(), "/api/v1/admin/refunds/999999999/confirm", body("note", "Missing")),
                404,
                "RESOURCE_NOT_FOUND");
        assertError(
                postAdmin(admin.accessToken(), "/api/v1/admin/refunds/999999999/cancel", body("note", "Missing")),
                404,
                "RESOURCE_NOT_FOUND");
    }

    @Test
    void refund_timeout_stays_refund_pending_flagged_and_escalates_after_twenty_four_hours() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1200.00", 2);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "refund-timeout");
        long addressId = createAddress(customer.accessToken(), "Timeout Buyer", "0771234567");
        PaidOrder order = createPaidOnlineOrder(admin, customer, addressId, fixture);
        String refundPath = "/api/v1/admin/payments/" + order.paymentId() + "/refunds";

        scriptRefundOutcome(admin.accessToken(), order.paymentReference(), "TIMEOUT");
        String timeoutKey = key("refund-timeout");
        MvcResult timeout = postAdminWithKey(
                admin.accessToken(), refundPath, timeoutKey, body("reason", "Customer cancelled before dispatch"));
        assertThat(timeout.getResponse().getStatus()).isEqualTo(202);
        JsonNode timeoutRefund = parse(timeout);
        assertThat(timeoutRefund.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(timeoutRefund.get("providerStatus").asString()).isEqualTo("TIMEOUT");
        assertThat(timeoutRefund.get("flagged").asBoolean()).isTrue();
        assertThat(timeoutRefund.get("escalated").asBoolean()).isFalse();
        assertThat(timeoutRefund.get("providerReference").isNull()).isTrue();
        long refundId = timeoutRefund.get("id").asLong();
        assertThat(paymentStatus(order.paymentId())).isEqualTo("REFUND_PENDING");
        assertThat(auditCount("REFUND_REQUESTED", "REFUND", refundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_TIMEOUT", "REFUND", refundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_REJECTED", "REFUND", refundId)).isZero();

        JsonNode detail = adminRefund(admin.accessToken(), refundId);
        assertThat(detail.get("refund").get("flagged").asBoolean()).isTrue();
        assertThat(detail.get("refund").get("status").asString()).isEqualTo("PROCESSING");
        assertThat(detail.get("payment").get("status").asString()).isEqualTo("REFUND_PENDING");
        assertThat(detail.get("history")).hasSize(2);
        assertThat(detail.get("history").get(1).get("action").asString()).isEqualTo("REFUND_TIMEOUT");

        // A timed-out refund can be retried by an admin refund request with a fresh key.
        String retryKey = key("refund-after-timeout");
        MvcResult retry = postAdminWithKey(
                admin.accessToken(), refundPath, retryKey, body("reason", "Retry after timeout"));
        assertThat(retry.getResponse().getStatus()).isEqualTo(409);
        assertThat(parse(retry).get("code").asString()).isEqualTo("INVALID_STATE_TRANSITION");
        assertThat(refundCountForPayment(order.paymentId())).isEqualTo(1);

        // Age the refund beyond 24 hours: the view escalates and stays flagged.
        jdbcTemplate.update(
                "UPDATE refunds SET created_at = DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 25 HOUR) WHERE id = ?", refundId);
        JsonNode aged = adminRefund(admin.accessToken(), refundId);
        assertThat(aged.get("refund").get("flagged").asBoolean()).isTrue();
        assertThat(aged.get("refund").get("escalated").asBoolean()).isTrue();
        JsonNode escalatedList = getJson(admin.accessToken(), "/api/v1/admin/refunds?status=PROCESSING&pageSize=100");
        assertThat(escalatedList.get("items").toString()).contains("\"id\":" + refundId);

        // Admin confirmation still settles the PROCESSING refund and payment.
        JsonNode confirmed = postAdminOk(
                admin.accessToken(),
                "/api/v1/admin/refunds/" + refundId + "/confirm",
                body("note", "Verified settled at bank"));
        assertThat(confirmed.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(confirmed.get("escalated").asBoolean()).isFalse();
        assertThat(confirmed.get("flagged").asBoolean()).isFalse();
        assertThat(paymentStatus(order.paymentId())).isEqualTo("REFUNDED");
        assertThat(outboxCount("REFUND_COMPLETED:" + refundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_CONFIRMED", "REFUND", refundId)).isEqualTo(1);
    }

    @Test
    void non_card_payments_use_manual_refund_branch_with_cancel_confirm_and_forty_eight_hour_escalation()
            throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1000.00", 2);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "refund-manual");
        long addressId = createAddress(customer.accessToken(), "Manual Buyer", "0771234567");

        JsonNode placed = placeOnlineOrder(customer.accessToken(), fixture.variantId(), 1, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        String reference = placed.get("payment").get("providerReference").asString();
        long paymentId = placed.get("payment").get("id").asLong();
        // A signed success notification carrying a non-card wallet method lands in MANUAL mode.
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/webhooks/payments/fake")
                        .contentType(org.springframework.http.MediaType.APPLICATION_FORM_URLENCODED)
                        .content(signedNotification(orderNumber, reference, "1350.00", "2", "KOKO", "Wallet payment")))
                .andReturn();
        assertThat(paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(jdbcTemplate.queryForObject("SELECT method_detail FROM payments WHERE id = ?", String.class, paymentId))
                .isEqualTo("KOKO");

        String refundPath = "/api/v1/admin/payments/" + paymentId + "/refunds";
        String firstKey = key("manual-refund");
        MvcResult manualRequest = postAdminWithKey(
                admin.accessToken(), refundPath, firstKey, body("reason", "Wallet refund requested"));
        assertThat(manualRequest.getResponse().getStatus()).isEqualTo(202);
        JsonNode manualRefund = parse(manualRequest);
        assertThat(manualRefund.get("mode").asString()).isEqualTo("MANUAL");
        assertThat(manualRefund.get("status").asString()).isEqualTo("MANUAL_PENDING");
        assertThat(manualRefund.get("origin").asString()).isEqualTo("ADMIN");
        assertThat(manualRefund.get("providerReference").isNull()).isTrue();
        assertThat(manualRefund.get("flagged").asBoolean()).isFalse();
        assertThat(manualRefund.get("escalated").asBoolean()).isFalse();
        long firstRefundId = manualRefund.get("id").asLong();
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUND_PENDING");

        // MANUAL_PENDING escalates after 48 hours (reconciled threshold).
        jdbcTemplate.update(
                "UPDATE refunds SET created_at = DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 49 HOUR) WHERE id = ?",
                firstRefundId);
        JsonNode agedManual = adminRefund(admin.accessToken(), firstRefundId);
        assertThat(agedManual.get("refund").get("escalated").asBoolean()).isTrue();
        assertThat(agedManual.get("refund").get("flagged").asBoolean()).isTrue();

        // Cancelling a MANUAL_PENDING refund returns the payment to PAID.
        JsonNode cancelled = postAdminOk(
                admin.accessToken(),
                "/api/v1/admin/refunds/" + firstRefundId + "/cancel",
                body("note", "Customer preferred bank transfer"));
        assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("note").asString()).isEqualTo("Customer preferred bank transfer");
        assertThat(cancelled.get("escalated").asBoolean()).isFalse();
        assertThat(paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(auditCount("REFUND_CANCELLED", "REFUND", firstRefundId)).isEqualTo(1);
        assertThat(outboxCount("REFUND_COMPLETED:" + firstRefundId)).isZero();
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/refunds/" + firstRefundId + "/confirm",
                        body("note", "Already cancelled")),
                409,
                "INVALID_STATE_TRANSITION");

        // A fresh key records a new MANUAL_PENDING refund which the admin confirms.
        String secondKey = key("manual-refund-confirm");
        MvcResult secondRequest = postAdminWithKey(
                admin.accessToken(), refundPath, secondKey, body("reason", "Wallet refund retried", "note", "Bank slip #42"));
        assertThat(secondRequest.getResponse().getStatus()).isEqualTo(202);
        JsonNode secondRefund = parse(secondRequest);
        long secondRefundId = secondRefund.get("id").asLong();
        assertThat(secondRefund.get("status").asString()).isEqualTo("MANUAL_PENDING");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUND_PENDING");

        JsonNode confirmed = postAdminOk(
                admin.accessToken(),
                "/api/v1/admin/refunds/" + secondRefundId + "/confirm",
                body("note", "Transfer completed, ref 42"));
        assertThat(confirmed.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(confirmed.get("mode").asString()).isEqualTo("MANUAL");
        assertThat(confirmed.get("providerStatus").asString()).isEqualTo("MANUAL_CONFIRMED");
        assertThat(confirmed.get("note").asString()).isEqualTo("Transfer completed, ref 42");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(auditCount("REFUND_CONFIRMED", "REFUND", secondRefundId)).isEqualTo(1);
        assertThat(outboxCount("REFUND_COMPLETED:" + secondRefundId)).isEqualTo(1);
    }

    @Test
    void chargeback_is_recorded_for_admin_and_never_auto_refunded() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1100.00", 2);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "chargeback");
        long addressId = createAddress(customer.accessToken(), "Chargeback Buyer", "0771234567");
        PaidOrder order = createPaidOnlineOrder(admin, customer, addressId, fixture);

        JsonNode ack = postSignedWebhook(
                "fake", signedNotification(order.orderNumber(), order.paymentReference(), order.amount(), "-3"));
        assertThat(ack.get("status").asString()).isEqualTo("OK");
        assertThat(paymentStatus(order.paymentId())).isEqualTo("CHARGEBACK");
        assertThat(refundCountForPayment(order.paymentId())).isZero();

        JsonNode customerOrder = getOrder(customer.accessToken(), order.orderNumber());
        assertThat(customerOrder.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(customerOrder.get("payment").get("status").asString()).isEqualTo("CHARGEBACK");

        assertThat(auditCount("PAYMENT_CHARGEBACK", "PAYMENT", order.paymentId())).isEqualTo(1);
        Map<String, Object> chargebackAudit = latestAudit("PAYMENT_CHARGEBACK", "PAYMENT", order.paymentId());
        assertThat(chargebackAudit.get("actor_user_id")).isNull();
        assertThat(String.valueOf(chargebackAudit.get("detail")))
                .contains("flaggedForAdmin", order.orderNumber(), order.paymentReference(), "GATEWAY");

        JsonNode detail = adminPayment(admin.accessToken(), order.paymentId());
        assertThat(detail.get("status").asString()).isEqualTo("CHARGEBACK");
        assertThat(detail.get("chargeback").asBoolean()).isTrue();
        assertThat(detail.get("refunds")).isEmpty();
        assertThat(detail.get("events")).hasSize(2);
        assertThat(detail.get("events").get(1).get("eventType").asString()).isEqualTo("PAYMENT_CHARGEBACK");
        assertThat(detail.get("events").get(1).get("processingResult").asString()).isEqualTo("CHARGEBACK_RECORDED");

        JsonNode list = getJson(admin.accessToken(), "/api/v1/admin/payments?status=CHARGEBACK&pageSize=100");
        assertThat(list.get("items").toString()).contains("\"id\":" + order.paymentId());
        for (JsonNode item : list.get("items")) {
            assertThat(item.get("status").asString()).isEqualTo("CHARGEBACK");
            assertThat(item.get("chargeback").asBoolean()).isTrue();
        }

        // A chargeback payment cannot start a refund.
        MvcResult blocked = postAdminWithKey(
                admin.accessToken(),
                "/api/v1/admin/payments/" + order.paymentId() + "/refunds",
                key("chargeback-refund"),
                body("reason", "Attempted refund on chargeback"));
        assertError(blocked, 409, "INVALID_STATE_TRANSITION");
        assertThat(refundCountForPayment(order.paymentId())).isZero();

        // A duplicate chargeback notification is deduplicated and does not write a second audit row.
        postSignedWebhook(
                "fake", signedNotification(order.orderNumber(), order.paymentReference(), order.amount(), "-3"));
        assertThat(auditCount("PAYMENT_CHARGEBACK", "PAYMENT", order.paymentId())).isEqualTo(1);
    }
}
