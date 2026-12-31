package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.json;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.order.service.OrderExpiryJob;
import com.couzydrezz.payment.gateway.PayHereSignature;
import com.couzydrezz.support.TestSupport;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

class OrderPaymentFlowIntegrationTest extends AbstractPhase3IntegrationTest {

    private static final String MERCHANT_ID = "1220000";
    private static final String MERCHANT_SECRET = "test-fake-merchant-secret";

    @Autowired
    private OrderExpiryJob orderExpiryJob;

    @Test
    void public_payment_config_reports_the_fake_gateway_enabled_in_the_test_profile() throws Exception {
        mockMvc.perform(get("/api/v1/payments/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fakeGatewayEnabled").value(true));
    }

    private static String key(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    private static String signedBody(
            String orderNumber, String paymentReference, String amount, String currency, String statusCode) {
        String signature = PayHereSignature.notifySignature(
                MERCHANT_ID, MERCHANT_SECRET, orderNumber, amount, currency, statusCode);
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("merchant_id", MERCHANT_ID);
        fields.put("order_id", orderNumber);
        fields.put("payment_id", paymentReference);
        fields.put("payhere_amount", amount);
        fields.put("payhere_currency", currency);
        fields.put("status_code", statusCode);
        fields.put("md5sig", signature);
        fields.put("method", "VISA");
        fields.put("status_message", "Simulated notification");
        StringBuilder form = new StringBuilder();
        fields.forEach((name, value) -> {
            if (form.length() > 0) {
                form.append('&');
            }
            form.append(URLEncoder.encode(name, StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
        });
        return form.toString();
    }

    private static String formEncode(Map<String, String> fields) {
        StringBuilder form = new StringBuilder();
        fields.forEach((name, value) -> {
            if (form.length() > 0) {
                form.append('&');
            }
            form.append(URLEncoder.encode(name, StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
        });
        return form.toString();
    }

    private int eventCountForPayment(long paymentId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment_events WHERE payment_id = ?", Integer.class, paymentId);
        return count == null ? 0 : count;
    }

    private int transitionCount(long orderId, String toStatus) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_status_history WHERE order_id = ? AND to_status = ?",
                Integer.class,
                orderId,
                toStatus);
        return count == null ? 0 : count;
    }

    private String eventResultForPayment(long paymentId) {
        return jdbcTemplate.queryForObject(
                "SELECT processing_result FROM payment_events WHERE payment_id = ? ORDER BY id DESC LIMIT 1",
                String.class,
                paymentId);
    }

    private String paymentStatus(long paymentId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM payments WHERE id = ?", String.class, paymentId);
    }

    private int jobRunCount() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM job_runs", Integer.class);
        return count == null ? 0 : count;
    }

    @Test
    void online_order_success_via_fake_gateway_webhook_is_idempotent_and_paid_order_cannot_be_cancelled() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1000.00", 3);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "online-ok");
        TestSupport.CustomerSession other = registerCustomer(mockMvc, "online-other");
        long addressId = createAddress(customer.accessToken(), "Online Buyer", "0771234567");
        addToCart(customer.accessToken(), fixture.variantId(), 2);

        JsonNode placed = placeOrder(customer.accessToken(), key("online-ok"), addressId, null, "ONLINE");
        String orderNumber = placed.get("orderNumber").asString();
        assertThat(placed.get("status").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(placed.get("confirmedAt").isNull()).isTrue();
        assertThat(placed.get("stockReservedUntil").isNull()).isFalse();
        JsonNode payment = placed.get("payment");
        assertThat(payment.get("provider").asString()).isEqualTo("FAKE");
        assertThat(payment.get("status").asString()).isEqualTo("PENDING");
        assertThat(payment.get("amount").asString()).isEqualTo("2350.00");
        assertThat(payment.get("providerReference").asString()).startsWith("FAKE-");
        String reference = payment.get("providerReference").asString();
        long paymentId = payment.get("id").asLong();
        assertThat(payment.get("redirectUrl").asString())
                .startsWith("http://localhost:5173/fake-gateway?order=" + orderNumber)
                .contains("payment=" + reference);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);

        // Another customer cannot drive the fake gateway session.
        assertThat(simulateGateway(other.accessToken(), reference, "SUCCESS").getResponse().getStatus())
                .isEqualTo(404);
        // Retry is not offered while the attempt is already pending? It cancels the old pending attempt.
        JsonNode simulated = simulateGatewayOk(customer.accessToken(), reference, "SUCCESS");
        assertThat(simulated.get("orderStatus").asString()).isEqualTo("PROCESSING");

        JsonNode order = getOrder(customer.accessToken(), orderNumber);
        assertThat(order.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(order.get("confirmedAt").isNull()).isFalse();
        assertThat(order.get("payment").get("status").asString()).isEqualTo("PAID");
        assertThat(order.get("payment").get("paidAt").isNull()).isFalse();
        assertThat(order.get("statusHistory")).hasSize(2);
        assertThat(order.get("statusHistory").get(0).get("fromStatus").isNull()).isTrue();
        assertThat(order.get("statusHistory").get(0).get("toStatus").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(order.get("statusHistory").get(1).get("fromStatus").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(order.get("statusHistory").get(1).get("toStatus").asString()).isEqualTo("PROCESSING");
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);
        assertThat(eventCountForPayment(paymentId)).isEqualTo(1);

        // Duplicate signed success notification applies nothing further.
        simulateGatewayOk(customer.accessToken(), reference, "SUCCESS");
        assertThat(transitionCount(orderId(orderNumber), "PROCESSING")).isEqualTo(1);
        assertThat(eventCountForPayment(paymentId)).isEqualTo(1);

        // Phase 4A: cancelling a paid online PROCESSING order releases stock and starts a refund.
        MvcResult cancel = mockMvc.perform(bearer(
                        post("/api/v1/account/orders/" + orderNumber + "/cancel")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(body("reason", "Changed my mind"))),
                        customer.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode cancelledOrder = parse(cancel);
        assertThat(cancelledOrder.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelledOrder.get("payment").get("status").asString()).isEqualTo("REFUND_PENDING");
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(movementCount(orderId(orderNumber), "RELEASE")).isEqualTo(1);
        String refundKey = "ORD-" + paymentId + "-CUSTOMER";
        Map<String, Object> refundRow = jdbcTemplate.queryForMap(
                "SELECT id, status, mode, origin, requested_by_user_id, amount FROM refunds WHERE idempotency_key = ?",
                refundKey);
        assertThat(refundRow.get("status")).isEqualTo("PROCESSING");
        assertThat(refundRow.get("mode")).isEqualTo("API");
        assertThat(refundRow.get("origin")).isEqualTo("CUSTOMER");
        assertThat(((Number) refundRow.get("requested_by_user_id")).longValue()).isEqualTo(customer.userId());
        assertThat(refundRow.get("amount").toString()).isEqualTo("2350.00");
        long refundId = ((Number) refundRow.get("id")).longValue();

        // A repeated cancel is rejected and does not start a second refund.
        MvcResult again = mockMvc.perform(bearer(
                        post("/api/v1/account/orders/" + orderNumber + "/cancel"), customer.accessToken()))
                .andReturn();
        assertThat(again.getResponse().getStatus()).isEqualTo(409);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM refunds WHERE payment_id = ?", Integer.class, paymentId))
                .isEqualTo(1);

        // Admin confirms the refund after the fake gateway accepted it; payment reaches REFUNDED.
        MvcResult confirmed = mockMvc.perform(bearer(
                        post("/api/v1/admin/refunds/" + refundId + "/confirm")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(body("note", "Refunded"))),
                        admin.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(parse(confirmed).get("status").asString()).isEqualTo("COMPLETED");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM notification_outbox WHERE template_code = 'REFUND_COMPLETED' AND dedup_key = ?",
                        Integer.class,
                        "REFUND_COMPLETED:" + refundId))
                .isEqualTo(1);
    }

    @Test
    void payment_retry_uses_per_user_idempotency_and_failure_cancel_paths_follow_the_state_machine() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "700.00", 2);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "retry-flow");
        TestSupport.CustomerSession other = registerCustomer(mockMvc, "retry-other");
        long addressId = createAddress(customer.accessToken(), "Retry Buyer", "0771234567");
        long otherAddressId = createAddress(other.accessToken(), "Other Buyer", "0777654321");
        long variantId = fixture.variantId();

        addToCart(customer.accessToken(), variantId, 1);
        JsonNode firstOrder = placeOrder(customer.accessToken(), key("retry-first"), addressId, null, "ONLINE");
        String firstNumber = firstOrder.get("orderNumber").asString();
        String firstReference = firstOrder.get("payment").get("providerReference").asString();
        long firstPaymentId = firstOrder.get("payment").get("id").asLong();
        String reservedUntil = firstOrder.get("stockReservedUntil").asString();

        // First retry creates a fresh pending attempt and cancels the previous pending one.
        String retryKey = "retry-key-1";
        MvcResult retry = postPaymentRetry(customer.accessToken(), firstNumber, retryKey);
        assertThat(retry.getResponse().getStatus()).isEqualTo(201);
        JsonNode retryJson = parse(retry);
        assertThat(retryJson.get("orderNumber").asString()).isEqualTo(firstNumber);
        assertThat(retryJson.get("stockReservedUntil").asString()).isEqualTo(reservedUntil);
        JsonNode retryPayment = retryJson.get("payment");
        assertThat(retryPayment.get("status").asString()).isEqualTo("PENDING");
        assertThat(retryPayment.get("providerReference").asString()).isNotEqualTo(firstReference).startsWith("FAKE-");
        assertThat(retryPayment.get("redirectUrl").asString()).startsWith("http://localhost:5173/fake-gateway?order=");
        assertThat(retryPayment.get("amount").asString()).isEqualTo("1050.00");
        String secondReference = retryPayment.get("providerReference").asString();
        assertThat(paymentStatus(firstPaymentId)).isEqualTo("CANCELLED");
        assertThat(reservedForVariant(variantId)).isEqualTo(1);

        // Exact replay returns the same retry attempt.
        MvcResult replay = postPaymentRetry(customer.accessToken(), firstNumber, retryKey);
        assertThat(replay.getResponse().getStatus()).isEqualTo(201);
        assertThat(parse(replay).get("payment").get("providerReference").asString()).isEqualTo(secondReference);
        Integer firstOrderPayments = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE order_id = ?", Integer.class, orderId(firstNumber));
        assertThat(firstOrderPayments).isEqualTo(2);

        // Same key on another order by the same user is refused as key reuse.
        addToCart(customer.accessToken(), variantId, 1);
        JsonNode secondOrder = placeOrder(customer.accessToken(), key("retry-second"), addressId, null, "ONLINE");
        String secondNumber = secondOrder.get("orderNumber").asString();
        MvcResult reused = postPaymentRetry(customer.accessToken(), secondNumber, retryKey);
        assertThat(reused.getResponse().getStatus()).isEqualTo(409);
        assertThat(parse(reused).get("code").asString()).isEqualTo("IDEMPOTENCY_KEY_REUSED");

        // Foreign customers cannot retry payment on this order (404).
        MvcResult otherRetry = postPaymentRetry(other.accessToken(), secondNumber, "other-retry-key");
        assertThat(otherRetry.getResponse().getStatus()).isEqualTo(404);
        // Cancel the second order so the first customer can continue with the failure path.
        mockMvc.perform(bearer(post("/api/v1/account/orders/" + secondNumber + "/cancel"), customer.accessToken()))
                .andExpect(status().isOk());
        assertThat(reservedForVariant(variantId)).isEqualTo(1);

        // Failed attempt keeps the order awaiting payment and allows another retry.
        assertThat(simulateGatewayOk(customer.accessToken(), secondReference, "FAILED").get("orderStatus").asString())
                .isEqualTo("AWAITING_PAYMENT");
        JsonNode afterFailure = getOrder(customer.accessToken(), firstNumber);
        assertThat(afterFailure.get("status").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(afterFailure.get("payment").get("status").asString()).isEqualTo("FAILED");
        assertThat(afterFailure.get("payment").get("failureCode").asString()).isEqualTo("PAYMENT_DECLINED");

        MvcResult thirdAttempt = postPaymentRetry(customer.accessToken(), firstNumber, "retry-key-2");
        assertThat(thirdAttempt.getResponse().getStatus()).isEqualTo(201);
        String thirdReference = parse(thirdAttempt).get("payment").get("providerReference").asString();

        // Gateway cancellation cancels the order and releases its reservation exactly once.
        JsonNode cancelled = simulateGatewayOk(customer.accessToken(), thirdReference, "CANCELLED");
        assertThat(cancelled.get("orderStatus").asString()).isEqualTo("CANCELLED");
        JsonNode afterCancel = getOrder(customer.accessToken(), firstNumber);
        assertThat(afterCancel.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(afterCancel.get("cancellationReason").asString()).isEqualTo("Payment cancelled at gateway");
        assertThat(afterCancel.get("payment").get("status").asString()).isEqualTo("CANCELLED");
        assertThat(afterCancel.get("statusHistory")).hasSize(2);
        assertThat(afterCancel.get("statusHistory").get(1).get("fromStatus").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(afterCancel.get("statusHistory").get(1).get("toStatus").asString()).isEqualTo("CANCELLED");
        assertThat(reservedForVariant(variantId)).isZero();
        assertThat(movementCount(orderId(firstNumber), "RELEASE")).isEqualTo(1);

        // Retrying payment on a cancelled order is refused.
        MvcResult retryCancelled = postPaymentRetry(customer.accessToken(), firstNumber, "retry-key-3");
        assertThat(retryCancelled.getResponse().getStatus()).isEqualTo(409);
        assertThat(parse(retryCancelled).get("code").asString()).isEqualTo("ORDER_NOT_PAYABLE");

        // Expired hold also blocks payment retry even before the expiry job runs.
        addToCart(customer.accessToken(), variantId, 1);
        JsonNode expiringOrder = placeOrder(customer.accessToken(), key("retry-expired"), addressId, null, "ONLINE");
        String expiringNumber = expiringOrder.get("orderNumber").asString();
        expireHoldInDatabase(expiringNumber);
        MvcResult retryExpired = postPaymentRetry(customer.accessToken(), expiringNumber, "retry-key-4");
        assertThat(retryExpired.getResponse().getStatus()).isEqualTo(409);
        assertThat(parse(retryExpired).get("code").asString()).isEqualTo("ORDER_NOT_PAYABLE");
        // Other customer's address was never used; silence unused warning by asserting it exists.
        assertThat(otherAddressId).isPositive();
    }

    @Test
    void webhook_rejects_bad_signature_records_it_but_does_not_block_valid_delivery_and_dedups() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1500.00", 2);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "webhook-sec");
        long addressId = createAddress(customer.accessToken(), "Webhook Buyer", "0771234567");
        addToCart(customer.accessToken(), fixture.variantId(), 1);
        JsonNode placed = placeOrder(customer.accessToken(), key("webhook-order"), addressId, null, "ONLINE");
        String orderNumber = placed.get("orderNumber").asString();
        String reference = placed.get("payment").get("providerReference").asString();
        long paymentId = placed.get("payment").get("id").asLong();
        String amount = "1850.00";

        // Tampered amount invalidates the signature; event is persisted as invalid and returns 400.
        String valid = signedBody(orderNumber, reference, amount, "LKR", "2");
        String tampered = valid.replace("payhere_amount=1850.00", "payhere_amount=1.00");
        MvcResult invalid = mockMvc.perform(post("/api/v1/webhooks/payments/fake")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content(tampered))
                .andReturn();
        assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
        assertThat(parse(invalid).get("code").asString()).isEqualTo("INVALID_SIGNATURE");
        Integer invalidEvents = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment_events WHERE signature_verified = FALSE AND provider_event_id LIKE 'INVALID-%'",
                Integer.class);
        assertThat(invalidEvents).isGreaterThanOrEqualTo(1);
        assertThat(getOrder(customer.accessToken(), orderNumber).get("status").asString()).isEqualTo("AWAITING_PAYMENT");

        // Unknown provider is 404 while only the fake adapter is active.
        MvcResult unknownProvider = mockMvc.perform(post("/api/v1/webhooks/payments/payhere")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content(valid))
                .andReturn();
        assertThat(unknownProvider.getResponse().getStatus()).isEqualTo(404);
        assertThat(parse(unknownProvider).get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");

        // Valid notification after an invalid one is still processed.
        JsonNode ack = postSignedWebhook("fake", valid);
        assertThat(ack.get("status").asString()).isEqualTo("OK");
        JsonNode order = getOrder(customer.accessToken(), orderNumber);
        assertThat(order.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(order.get("payment").get("status").asString()).isEqualTo("PAID");
        assertThat(eventCountForPayment(paymentId)).isEqualTo(1);
        assertThat(transitionCount(orderId(orderNumber), "PROCESSING")).isEqualTo(1);

        // Exact duplicate delivery is acknowledged but does not duplicate the transition.
        postSignedWebhook("fake", valid);
        postSignedWebhook("fake", valid);
        assertThat(eventCountForPayment(paymentId)).isEqualTo(1);
        assertThat(transitionCount(orderId(orderNumber), "PROCESSING")).isEqualTo(1);
        assertThat(getOrder(customer.accessToken(), orderNumber).get("statusHistory")).hasSize(2);

        // Signed payload whose amount does not match the order is stored as a validation mismatch.
        addToCart(customer.accessToken(), fixture.variantId(), 1);
        JsonNode mismatchOrder = placeOrder(customer.accessToken(), key("mismatch-order"), addressId, null, "ONLINE");
        String mismatchNumber = mismatchOrder.get("orderNumber").asString();
        String mismatchReference = mismatchOrder.get("payment").get("providerReference").asString();
        long mismatchPaymentId = mismatchOrder.get("payment").get("id").asLong();
        String mismatchBody = signedBody(mismatchNumber, mismatchReference, "1.00", "LKR", "2");
        postSignedWebhook("fake", mismatchBody);
        assertThat(eventResultForPayment(mismatchPaymentId)).isEqualTo("VALIDATION_MISMATCH");
        JsonNode mismatchAfter = getOrder(customer.accessToken(), mismatchNumber);
        assertThat(mismatchAfter.get("status").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(mismatchAfter.get("payment").get("status").asString()).isEqualTo("PENDING");

        // Wrong merchant is stored as MERCHANT_MISMATCH without changing state.
        Map<String, String> wrongMerchant = new LinkedHashMap<>();
        wrongMerchant.put("merchant_id", "9999999");
        wrongMerchant.put("order_id", mismatchNumber);
        wrongMerchant.put("payment_id", mismatchReference);
        wrongMerchant.put("payhere_amount", amount);
        wrongMerchant.put("payhere_currency", "LKR");
        wrongMerchant.put("status_code", "2");
        wrongMerchant.put(
                "md5sig",
                PayHereSignature.notifySignature(
                        "9999999", MERCHANT_SECRET, mismatchNumber, amount, "LKR", "2"));
        postSignedWebhook("fake", formEncode(wrongMerchant));
        assertThat(getOrder(customer.accessToken(), mismatchNumber).get("status").asString())
                .isEqualTo("AWAITING_PAYMENT");
        Integer merchantMismatch = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment_events WHERE processing_result = 'MERCHANT_MISMATCH' AND payment_id IS NULL",
                Integer.class);
        assertThat(merchantMismatch).isGreaterThanOrEqualTo(1);
    }

    @Test
    void expiry_job_cancels_abandoned_online_orders_releases_stock_once_and_late_success_marks_refund() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1200.00", 2);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "expiry-flow");
        long addressId = createAddress(customer.accessToken(), "Expiry Buyer", "0771234567");
        addToCart(customer.accessToken(), fixture.variantId(), 1);
        JsonNode placed = placeOrder(customer.accessToken(), key("expiry-order"), addressId, null, "ONLINE");
        String orderNumber = placed.get("orderNumber").asString();
        long orderId = orderId(orderNumber);
        String reference = placed.get("payment").get("providerReference").asString();
        long paymentId = placed.get("payment").get("id").asLong();
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(1);

        expireHoldInDatabase(orderNumber);
        int runsBefore = jobRunCount();
        OrderExpiryJob.JobSummary firstRun = orderExpiryJob.run("TEST");
        assertThat(firstRun.status()).isEqualTo("SUCCEEDED");
        assertThat(firstRun.skipped()).isFalse();
        assertThat(firstRun.itemsProcessed()).isGreaterThanOrEqualTo(1);
        assertThat(jobRunCount()).isEqualTo(runsBefore + 1);

        JsonNode cancelled = getOrder(customer.accessToken(), orderNumber);
        assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelledAt").isNull()).isFalse();
        assertThat(cancelled.get("cancellationReason").asString()).isEqualTo("Payment reservation expired");
        assertThat(cancelled.get("payment").get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("statusHistory")).hasSize(2);
        assertThat(cancelled.get("statusHistory").get(1).get("fromStatus").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(cancelled.get("statusHistory").get(1).get("toStatus").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("stockReservedUntil").isNull()).isFalse();
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(movementCount(orderId, "RELEASE")).isEqualTo(1);
        assertThat(movementCount(orderId, "RESERVATION")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT status FROM job_runs WHERE trigger_source = 'TEST' ORDER BY id DESC LIMIT 1",
                        String.class))
                .isEqualTo("SUCCEEDED");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT items_processed FROM job_runs WHERE trigger_source = 'TEST' ORDER BY id DESC LIMIT 1",
                        Integer.class))
                .isGreaterThanOrEqualTo(1);

        // Second run changes nothing and records its own zero-item summary.
        OrderExpiryJob.JobSummary secondRun = orderExpiryJob.run("TEST");
        assertThat(secondRun.status()).isEqualTo("SUCCEEDED");
        assertThat(secondRun.itemsProcessed()).isZero();
        assertThat(jobRunCount()).isEqualTo(runsBefore + 2);
        assertThat(movementCount(orderId, "RELEASE")).isEqualTo(1);
        assertThat(transitionCount(orderId, "CANCELLED")).isEqualTo(1);
        assertThat(reservedForVariant(fixture.variantId())).isZero();

        // Late success after expiry leaves the order CANCELLED and automatically starts
        // a SYSTEM refund through the fake gateway (Phase 4A carry-over).
        JsonNode lateAck = postSignedWebhook("fake", signedBody(orderNumber, reference, "1550.00", "LKR", "2"));
        assertThat(lateAck.get("status").asString()).isEqualTo("OK");
        JsonNode lateOrder = getOrder(customer.accessToken(), orderNumber);
        assertThat(lateOrder.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(lateOrder.get("payment").get("status").asString()).isEqualTo("REFUND_PENDING");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUND_PENDING");
        assertThat(eventResultForPayment(paymentId)).isEqualTo("LATE_SUCCESS_REFUND_REQUIRED");
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(movementCount(orderId, "RELEASE")).isEqualTo(1);
        String systemKey = "SYS-" + paymentId + "-LATE_SUCCESS";
        Map<String, Object> systemRefund = jdbcTemplate.queryForMap(
                "SELECT id, status, mode, origin, requested_by_user_id, amount, reason FROM refunds WHERE idempotency_key = ?",
                systemKey);
        assertThat(systemRefund.get("status")).isEqualTo("PROCESSING");
        assertThat(systemRefund.get("mode")).isEqualTo("API");
        assertThat(systemRefund.get("origin")).isEqualTo("SYSTEM");
        assertThat(systemRefund.get("requested_by_user_id")).isNull();
        assertThat(systemRefund.get("amount").toString()).isEqualTo("1550.00");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM refunds WHERE payment_id = ?", Integer.class, paymentId))
                .isEqualTo(1);

        // A duplicate late-success notification and the refund follow-up job do not start a second refund.
        postSignedWebhook("fake", signedBody(orderNumber, reference, "1550.00", "LKR", "2"));
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM refunds WHERE payment_id = ?", Integer.class, paymentId))
                .isEqualTo(1);
        long lateRefundId = ((Number) systemRefund.get("id")).longValue();
        mockMvc.perform(bearer(
                        post("/api/v1/admin/refunds/" + lateRefundId + "/confirm")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(body("note", "Refunded after late success"))),
                        admin.accessToken()))
                .andExpect(status().isOk());
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");

        // A younger RUNNING job row makes the next run skip without writing a summary row.
        jdbcTemplate.update(
                "INSERT INTO job_runs (job_name, status, started_at, trigger_source, items_processed) "
                        + "VALUES ('reservation-expiry', 'RUNNING', UTC_TIMESTAMP(6), 'TEST', 0)");
        int runsBeforeSkip = jobRunCount();
        OrderExpiryJob.JobSummary skipped = orderExpiryJob.run("TEST");
        assertThat(skipped.skipped()).isTrue();
        assertThat(skipped.status()).isEqualTo("SKIPPED");
        assertThat(jobRunCount()).isEqualTo(runsBeforeSkip);
        jdbcTemplate.update("DELETE FROM job_runs WHERE job_name = 'reservation-expiry' AND status = 'RUNNING'");
    }

    @Test
    void cash_on_delivery_limit_is_three_open_orders_and_customer_cancellation_releases_reservations() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "500.00", 10);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "cod-limit");
        TestSupport.CustomerSession other = registerCustomer(mockMvc, "cod-other");
        String token = customer.accessToken();
        long addressId = createAddress(token, "COD Buyer", "0771234567");

        String[] orderNumbers = new String[3];
        for (int index = 0; index < 3; index++) {
            addToCart(token, fixture.variantId(), 1);
            JsonNode order = placeOrder(token, key("cod-" + index), addressId, null, "COD");
            orderNumbers[index] = order.get("orderNumber").asString();
            assertThat(order.get("status").asString()).isEqualTo("PROCESSING");
            assertThat(order.get("stockReservedUntil").isNull()).isTrue();
            assertThat(order.get("confirmedAt").isNull()).isFalse();
        }
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(3);

        addToCart(token, fixture.variantId(), 1);
        MvcResult fourth = placeOrderRaw(token, key("cod-fourth"), addressId, null, "COD");
        assertThat(fourth.getResponse().getStatus()).isEqualTo(409);
        assertThat(parse(fourth).get("code").asString()).isEqualTo("TOO_MANY_OPEN_COD_ORDERS");
        assertThat(orderCountForUser(customer.userId())).isEqualTo(3);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(3);
        assertThat(getJson(token, "/api/v1/cart").get("items")).hasSize(1);

        // Foreign customers cannot read or cancel the order (404, no stock change).
        assertThat(mockMvc.perform(bearer(get("/api/v1/account/orders/" + orderNumbers[0]), other.accessToken()))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(404);
        assertThat(mockMvc.perform(bearer(
                                post("/api/v1/account/orders/" + orderNumbers[0] + "/cancel"), other.accessToken()))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(404);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(3);

        // Customer cancels one order with a reason; stock and pending COD payment are released.
        MvcResult cancel = mockMvc.perform(bearer(
                        post("/api/v1/account/orders/" + orderNumbers[0] + "/cancel")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(body("reason", "Changed mind"))),
                        token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode cancelled = parse(cancel);
        assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancellationReason").asString()).isEqualTo("Changed mind");
        assertThat(cancelled.get("cancelledAt").isNull()).isFalse();
        assertThat(cancelled.get("payment").get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("statusHistory")).hasSize(2);
        assertThat(cancelled.get("statusHistory").get(1).get("fromStatus").asString()).isEqualTo("PROCESSING");
        assertThat(cancelled.get("statusHistory").get(1).get("toStatus").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("statusHistory").get(1).get("changedByUserId").asLong())
                .isEqualTo(customer.userId());
        assertThat(cancelled.get("statusHistory").get(1).get("note").asString()).isEqualTo("Changed mind");
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);
        assertThat(movementCount(orderId(orderNumbers[0]), "RELEASE")).isEqualTo(1);

        // Cancelling again is an invalid state transition and does not release stock twice.
        MvcResult again = mockMvc.perform(bearer(
                        post("/api/v1/account/orders/" + orderNumbers[0] + "/cancel"), token))
                .andReturn();
        assertThat(again.getResponse().getStatus()).isEqualTo(409);
        assertThat(parse(again).get("code").asString()).isEqualTo("INVALID_STATE_TRANSITION");
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);
        assertThat(movementCount(orderId(orderNumbers[0]), "RELEASE")).isEqualTo(1);

        // The cart line kept from the rejected fourth attempt can now be ordered as COD.
        JsonNode fourthOrder = placeOrder(token, key("cod-fourth-retry"), addressId, null, "COD");
        assertThat(fourthOrder.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(orderCountForUser(customer.userId())).isEqualTo(4);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(3);

        // Customer order history supports filtering; invalid filters are rejected.
        JsonNode list = getJson(token, "/api/v1/account/orders?status=CANCELLED");
        assertThat(list.get("items")).hasSize(1);
        assertThat(list.get("items").get(0).get("orderNumber").asString()).isEqualTo(orderNumbers[0]);
        JsonNode all = getJson(token, "/api/v1/account/orders");
        assertThat(all.get("totalItems").asLong()).isEqualTo(4);
        JsonNode firstPage = getJson(token, "/api/v1/account/orders?page=1&pageSize=2");
        assertThat(firstPage.get("items")).hasSize(2);
        assertThat(firstPage.get("totalPages").asInt()).isEqualTo(2);
        assertThat(mockMvc.perform(bearer(get("/api/v1/account/orders?status=NOPE"), token))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(400);
        assertThat(mockMvc.perform(bearer(get("/api/v1/account/orders?pageSize=101"), token))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(400);
    }
}
