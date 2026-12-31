package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.support.TestSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * Phase 4A concurrency proofs (Sections 12.3 and 12.5): real threads with a
 * start latch and separate database transactions per request.
 */
class Phase4ConcurrencyIntegrationTest extends AbstractPhase4IntegrationTest {

    private <T> List<T> runConcurrently(int count, IntFunction<Callable<T>> factory) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(count);
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                Callable<T> task = factory.apply(index);
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(15, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static List<Integer> statuses(List<MvcResult> results) {
        return results.stream()
                .map(result -> result.getResponse().getStatus())
                .sorted()
                .toList();
    }

    private record PaidOrder(String orderNumber, long orderId, long paymentId, String reference) {}

    private PaidOrder createPaidOrder(
            TestSupport.CustomerSession admin, TestSupport.CustomerSession customer, long addressId, VariantFixture fixture)
            throws Exception {
        JsonNode placed = placeOnlineOrder(customer.accessToken(), fixture.variantId(), 1, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        String reference = placed.get("payment").get("providerReference").asString();
        payOnlineViaSimulate(customer.accessToken(), placed, "PROCESSING");
        return new PaidOrder(orderNumber, orderId(orderNumber), placed.get("payment").get("id").asLong(), reference);
    }

    @Test
    void simultaneous_refund_requests_start_exactly_one_refund() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1000.00", 3);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "race-refund-req");
        long addressId = createAddress(customer.accessToken(), "Race Refund", "0771234567");
        PaidOrder order = createPaidOrder(admin, customer, addressId, fixture);
        String refundPath = "/api/v1/admin/payments/" + order.paymentId() + "/refunds";

        List<MvcResult> results = runConcurrently(2, index -> () -> postAdminWithKey(
                admin.accessToken(),
                refundPath,
                "race-refund-key-" + index + "-" + System.nanoTime(),
                body("reason", "Race refund request")));

        assertThat(statuses(results)).containsExactly(202, 409);
        MvcResult loser = results.stream()
                .filter(result -> result.getResponse().getStatus() == 409)
                .findFirst()
                .orElseThrow();
        assertThat(parse(loser).get("code").asString()).isEqualTo("INVALID_STATE_TRANSITION");
        MvcResult winner = results.stream()
                .filter(result -> result.getResponse().getStatus() == 202)
                .findFirst()
                .orElseThrow();
        JsonNode winnerBody = parse(winner);
        assertThat(winnerBody.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(winnerBody.get("origin").asString()).isEqualTo("ADMIN");
        long refundId = winnerBody.get("id").asLong();

        assertThat(refundCountForPayment(order.paymentId())).isEqualTo(1);
        assertThat(refundStatus(refundId)).isEqualTo("PROCESSING");
        assertThat(paymentStatus(order.paymentId())).isEqualTo("REFUND_PENDING");
        assertThat(adminPayment(admin.accessToken(), order.paymentId()).get("refunds")).hasSize(1);
        assertThat(auditCount("REFUND_REQUESTED", "REFUND", refundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_ACCEPTED", "REFUND", refundId)).isEqualTo(1);
        assertThat(refundRowById(refundId).get("provider_reference")).asString().startsWith("FAKE-RF-");
    }

    @Test
    void ship_and_cancel_have_exactly_one_winner_and_stock_stays_correct() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "700.00", 5);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "race-ship-cancel");
        long addressId = createAddress(customer.accessToken(), "Race Fulfil", "0771234567");
        JsonNode placed = placeCodOrder(customer.accessToken(), fixture.variantId(), 2, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        long orderRef = orderId(orderNumber);
        long paymentId = placed.get("payment").get("id").asLong();
        assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(5);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);

        List<MvcResult> results = runConcurrently(2, index -> () -> {
            if (index == 0) {
                return postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/orders/" + orderNumber + "/ship",
                        body("carrier", "DHL", "trackingNumber", "RACE-TRK-1"));
            }
            return postAdmin(
                    admin.accessToken(),
                    "/api/v1/admin/orders/" + orderNumber + "/cancel",
                    body("reason", "Race cancellation"));
        });

        assertThat(statuses(results)).containsExactly(200, 409);
        MvcResult loser = results.stream()
                .filter(result -> result.getResponse().getStatus() == 409)
                .findFirst()
                .orElseThrow();
        assertThat(parse(loser).get("code").asString()).isEqualTo("INVALID_STATE_TRANSITION");

        String finalStatus = adminOrder(admin.accessToken(), orderNumber).get("status").asString();
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        if ("SHIPPED".equals(finalStatus)) {
            assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(3);
            assertThat(movementTypeCount(orderRef, "SALE")).isEqualTo(1);
            assertThat(movementTypeCount(orderRef, "RELEASE")).isZero();
            assertThat(historyCount(orderRef, "PROCESSING", "SHIPPED")).isEqualTo(1);
            assertThat(historyCount(orderRef, "PROCESSING", "CANCELLED")).isZero();
            assertThat(outboxCount("ORDER_SHIPPED:" + orderRef)).isEqualTo(1);
            assertThat(outboxCount("ORDER_CANCELLED:" + orderRef)).isZero();
            assertThat(auditCount("ORDER_SHIPPED", "ORDER", orderRef)).isEqualTo(1);
            assertThat(auditCount("ORDER_CANCELLED", "ORDER", orderRef)).isZero();
            assertThat(paymentStatus(paymentId)).isEqualTo("PENDING");
        } else {
            assertThat(finalStatus).isEqualTo("CANCELLED");
            assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(5);
            assertThat(movementTypeCount(orderRef, "RELEASE")).isEqualTo(1);
            assertThat(movementTypeCount(orderRef, "SALE")).isZero();
            assertThat(historyCount(orderRef, "PROCESSING", "CANCELLED")).isEqualTo(1);
            assertThat(historyCount(orderRef, "PROCESSING", "SHIPPED")).isZero();
            assertThat(outboxCount("ORDER_CANCELLED:" + orderRef)).isEqualTo(1);
            assertThat(outboxCount("ORDER_SHIPPED:" + orderRef)).isZero();
            assertThat(auditCount("ORDER_CANCELLED", "ORDER", orderRef)).isEqualTo(1);
            assertThat(auditCount("ORDER_SHIPPED", "ORDER", orderRef)).isZero();
            assertThat(paymentStatus(paymentId)).isEqualTo("CANCELLED");
        }
    }

    @Test
    void concurrent_shipments_of_two_orders_for_the_same_variant_keep_stock_exact() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "650.00", 5);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "race-two-ships");
        long addressId = createAddress(customer.accessToken(), "Stock Race", "0771234567");
        JsonNode first = placeCodOrder(customer.accessToken(), fixture.variantId(), 3, addressId);
        JsonNode second = placeCodOrder(customer.accessToken(), fixture.variantId(), 2, addressId);
        String firstNumber = first.get("orderNumber").asString();
        String secondNumber = second.get("orderNumber").asString();
        assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(5);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(5);

        List<MvcResult> results = runConcurrently(2, index -> () -> {
            String orderNumber = index == 0 ? firstNumber : secondNumber;
            return postAdmin(
                    admin.accessToken(),
                    "/api/v1/admin/orders/" + orderNumber + "/ship",
                    body("carrier", "DHL", "trackingNumber", "STOCK-RACE-" + index));
        });

        assertThat(statuses(results)).containsExactly(200, 200);
        assertThat(inventoryOnHand(fixture.variantId())).isZero();
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(movementTypeCount(orderId(firstNumber), "SALE")).isEqualTo(1);
        assertThat(movementTypeCount(orderId(secondNumber), "SALE")).isEqualTo(1);
        assertThat(adminOrder(admin.accessToken(), firstNumber).get("status").asString()).isEqualTo("SHIPPED");
        assertThat(adminOrder(admin.accessToken(), secondNumber).get("status").asString()).isEqualTo("SHIPPED");
    }

    @Test
    void duplicate_refund_confirmation_applies_only_once() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1100.00", 2);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "race-refund-confirm");
        long addressId = createAddress(customer.accessToken(), "Race Confirm", "0771234567");
        PaidOrder order = createPaidOrder(admin, customer, addressId, fixture);
        MvcResult requested = postAdminWithKey(
                admin.accessToken(),
                "/api/v1/admin/payments/" + order.paymentId() + "/refunds",
                key("race-confirm-request"),
                body("reason", "Confirm race"));
        assertThat(requested.getResponse().getStatus()).isEqualTo(202);
        long refundId = parse(requested).get("id").asLong();
        assertThat(refundStatus(refundId)).isEqualTo("PROCESSING");

        List<MvcResult> results = runConcurrently(2, index -> () -> postAdmin(
                admin.accessToken(),
                "/api/v1/admin/refunds/" + refundId + "/confirm",
                body("note", "Refunded to card")));

        assertThat(statuses(results)).containsExactly(200, 409);
        MvcResult loser = results.stream()
                .filter(result -> result.getResponse().getStatus() == 409)
                .findFirst()
                .orElseThrow();
        assertThat(parse(loser).get("code").asString()).isEqualTo("INVALID_STATE_TRANSITION");
        MvcResult winner = results.stream()
                .filter(result -> result.getResponse().getStatus() == 200)
                .findFirst()
                .orElseThrow();
        assertThat(parse(winner).get("status").asString()).isEqualTo("COMPLETED");

        Map<String, Object> refundRow = refundRowById(refundId);
        assertThat(refundRow.get("status")).isEqualTo("COMPLETED");
        assertThat(((Number) refundRow.get("confirmed_by_user_id")).longValue()).isEqualTo(admin.userId());
        assertThat(paymentStatus(order.paymentId())).isEqualTo("REFUNDED");
        assertThat(auditCount("REFUND_CONFIRMED", "REFUND", refundId)).isEqualTo(1);
        assertThat(outboxCount("REFUND_COMPLETED:" + refundId)).isEqualTo(1);
    }
}
