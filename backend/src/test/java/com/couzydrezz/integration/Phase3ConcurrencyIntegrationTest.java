package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.couzydrezz.order.service.OrderExpiryJob;
import com.couzydrezz.payment.gateway.PayHereSignature;
import com.couzydrezz.support.TestSupport;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * Phase 3 mandatory concurrency proof (Sections 12.3 and 12.5): real threads,
 * a start latch so requests contend, and separate database transactions per
 * request against MySQL.
 */
class Phase3ConcurrencyIntegrationTest extends AbstractPhase3IntegrationTest {

    @Autowired
    private OrderExpiryJob orderExpiryJob;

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

    private int orderCountForVariant(long variantId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_items WHERE variant_id = ?", Integer.class, variantId);
        return count == null ? 0 : count;
    }

    private int releaseCountForVariant(long variantId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inventory_movements WHERE variant_id = ? AND type = 'RELEASE'",
                Integer.class,
                variantId);
        return count == null ? 0 : count;
    }

    private int reservationCountForVariant(long variantId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inventory_movements WHERE variant_id = ? AND type = 'RESERVATION'",
                Integer.class,
                variantId);
        return count == null ? 0 : count;
    }

    private int paymentsForOrder(long orderId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE order_id = ?", Integer.class, orderId);
        return count == null ? 0 : count;
    }

    private static String signedSuccessBody(String orderNumber, String reference, String amount) {
        String merchant = "1220000";
        String secret = "test-fake-merchant-secret";
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("merchant_id", merchant);
        fields.put("order_id", orderNumber);
        fields.put("payment_id", reference);
        fields.put("payhere_amount", amount);
        fields.put("payhere_currency", "LKR");
        fields.put("status_code", "2");
        fields.put(
                "md5sig", PayHereSignature.notifySignature(merchant, secret, orderNumber, amount, "LKR", "2"));
        fields.put("method", "VISA");
        fields.put("status_message", "Payment successful");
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

    @Test
    void last_unit_is_reserved_exactly_once_when_two_customers_checkout_in_parallel() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1500.00", 1);
        TestSupport.CustomerSession first = registerCustomer(mockMvc, "race-last-a");
        TestSupport.CustomerSession second = registerCustomer(mockMvc, "race-last-b");
        long firstAddress = createAddress(first.accessToken(), "Race A", "0771234567");
        long secondAddress = createAddress(second.accessToken(), "Race B", "0777654321");
        addToCart(first.accessToken(), fixture.variantId(), 1);
        addToCart(second.accessToken(), fixture.variantId(), 1);

        String[] tokens = {first.accessToken(), second.accessToken()};
        long[] addresses = {firstAddress, secondAddress};
        List<MvcResult> results = runConcurrently(2, index -> () -> mockMvc.perform(bearer(
                        placeOrderRequest(
                                tokens[index],
                                "race-last-key-" + index,
                                addresses[index],
                                null,
                                "COD"),
                        tokens[index]))
                .andReturn());

        List<Integer> statuses = results.stream()
                .map(result -> result.getResponse().getStatus())
                .sorted()
                .toList();
        assertThat(statuses).containsExactly(201, 409);
        MvcResult loser = results.stream()
                .filter(result -> result.getResponse().getStatus() == 409)
                .findFirst()
                .orElseThrow();
        JsonNode loserBody = parse(loser);
        assertThat(loserBody.get("code").asString()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(1);
        assertThat(orderCountForVariant(fixture.variantId())).isEqualTo(1);
        assertThat(reservationCountForVariant(fixture.variantId())).isEqualTo(1);
        assertThat(releaseCountForVariant(fixture.variantId())).isZero();

        // Exactly one customer has an order and an empty cart; the loser keeps their cart line.
        int orderedCustomers = 0;
        for (TestSupport.CustomerSession session : List.of(first, second)) {
            if (orderCountForUser(session.userId()) == 1) {
                orderedCustomers++;
                assertThat(getJson(session.accessToken(), "/api/v1/cart").get("items")).isEmpty();
            } else {
                assertThat(orderCountForUser(session.userId())).isZero();
                assertThat(getJson(session.accessToken(), "/api/v1/cart").get("items")).hasSize(1);
            }
        }
        assertThat(orderedCustomers).isEqualTo(1);
    }

    @Test
    void parallel_retries_with_the_same_idempotency_key_create_exactly_one_order() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1100.00", 5);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "race-idem");
        long addressId = createAddress(customer.accessToken(), "Idem Buyer", "0771234567");
        addToCart(customer.accessToken(), fixture.variantId(), 2);

        String key = "parallel-same-key";
        List<MvcResult> results = runConcurrently(2, index -> () -> mockMvc.perform(bearer(
                        placeOrderRequest(customer.accessToken(), key, addressId, null, "COD"),
                        customer.accessToken()))
                .andReturn());

        assertThat(results).allSatisfy(result -> assertThat(result.getResponse().getStatus()).isEqualTo(201));
        String firstNumber = parse(results.get(0)).get("orderNumber").asString();
        String secondNumber = parse(results.get(1)).get("orderNumber").asString();
        assertThat(firstNumber).isEqualTo(secondNumber);
        assertThat(orderCountForUser(customer.userId())).isEqualTo(1);
        long orderId = orderId(firstNumber);
        assertThat(paymentsForOrder(orderId)).isEqualTo(1);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);
        assertThat(reservationCountForVariant(fixture.variantId())).isEqualTo(1);
        assertThat(getJson(customer.accessToken(), "/api/v1/cart").get("items")).isEmpty();
    }

    @Test
    void concurrent_cod_placements_cannot_exceed_the_three_open_order_limit() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "400.00", 10);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "race-cod");
        String token = customer.accessToken();
        long addressId = createAddress(token, "COD Race", "0771234567");
        for (int index = 0; index < 3; index++) {
            addToCart(token, fixture.variantId(), 1);
            JsonNode placed = placeOrder(token, "race-cod-seed-" + index, addressId, null, "COD");
            assertThat(placed.get("status").asString()).isEqualTo("PROCESSING");
        }
        addToCart(token, fixture.variantId(), 1);

        List<MvcResult> results = runConcurrently(4, index -> () -> mockMvc.perform(bearer(
                        placeOrderRequest(token, "race-cod-limit-" + index, addressId, null, "COD"), token))
                .andReturn());

        assertThat(results).allSatisfy(result -> {
            assertThat(result.getResponse().getStatus()).isEqualTo(409);
            assertThat(parse(result).get("code").asString()).isEqualTo("TOO_MANY_OPEN_COD_ORDERS");
        });
        assertThat(orderCountForUser(customer.userId())).isEqualTo(3);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(3);
        assertThat(reservationCountForVariant(fixture.variantId())).isEqualTo(3);
        assertThat(getJson(token, "/api/v1/cart").get("items")).hasSize(1);
    }

    @Test
    void duplicate_parallel_webhook_delivery_applies_only_one_transition() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "900.00", 2);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "race-webhook");
        long addressId = createAddress(customer.accessToken(), "Webhook Race", "0771234567");
        addToCart(customer.accessToken(), fixture.variantId(), 1);
        JsonNode placed = placeOrder(customer.accessToken(), "race-webhook-order", addressId, null, "ONLINE");
        String orderNumber = placed.get("orderNumber").asString();
        long orderId = orderId(orderNumber);
        String reference = placed.get("payment").get("providerReference").asString();
        long paymentId = placed.get("payment").get("id").asLong();
        String rawBody = signedSuccessBody(orderNumber, reference, "1250.00");

        List<MvcResult> results = runConcurrently(2, index -> () -> mockMvc.perform(
                        post("/api/v1/webhooks/payments/fake")
                                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                                .content(rawBody))
                .andReturn());

        assertThat(results).allSatisfy(result -> assertThat(result.getResponse().getStatus()).isEqualTo(200));
        JsonNode order = getOrder(customer.accessToken(), orderNumber);
        assertThat(order.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(order.get("payment").get("status").asString()).isEqualTo("PAID");
        Integer transitions = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_status_history WHERE order_id = ? AND to_status = 'PROCESSING'",
                Integer.class,
                orderId);
        assertThat(transitions).isEqualTo(1);
        Integer events = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment_events WHERE payment_id = ?", Integer.class, paymentId);
        assertThat(events).isEqualTo(1);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(1);
        assertThat(releaseCountForVariant(fixture.variantId())).isZero();
    }

    @Test
    void parallel_expiry_job_runs_release_expired_stock_exactly_once() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "950.00", 1);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "race-expiry");
        long addressId = createAddress(customer.accessToken(), "Expiry Race", "0771234567");
        addToCart(customer.accessToken(), fixture.variantId(), 1);
        JsonNode placed = placeOrder(customer.accessToken(), "race-expiry-order", addressId, null, "ONLINE");
        String orderNumber = placed.get("orderNumber").asString();
        long orderId = orderId(orderNumber);
        String reference = placed.get("payment").get("providerReference").asString();
        long paymentId = placed.get("payment").get("id").asLong();
        // Clear any expired orders left behind by earlier tests sharing this schema so this
        // concurrency proof observes only the order created above.
        orderExpiryJob.run("PRE-TEST");
        expireHoldInDatabase(orderNumber);
        Integer jobRunsBefore = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM job_runs", Integer.class);

        List<OrderExpiryJob.JobSummary> summaries = runConcurrently(
                2, index -> () -> orderExpiryJob.run("TEST"));

        int cancelledRunCount = 0;
        for (OrderExpiryJob.JobSummary summary : summaries) {
            if (!summary.skipped() && summary.status().equals("SUCCEEDED")) {
                cancelledRunCount++;
            }
        }
        assertThat(cancelledRunCount).isGreaterThanOrEqualTo(1);
        assertThat(summaries.stream().mapToInt(OrderExpiryJob.JobSummary::itemsProcessed).sum()).isEqualTo(1);
        JsonNode order = getOrder(customer.accessToken(), orderNumber);
        assertThat(order.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(order.get("payment").get("status").asString()).isEqualTo("CANCELLED");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM payments WHERE id = ?", String.class, paymentId))
                .isEqualTo("CANCELLED");
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(releaseCountForVariant(fixture.variantId())).isEqualTo(1);
        Integer cancelledTransitions = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_status_history WHERE order_id = ? AND to_status = 'CANCELLED'",
                Integer.class,
                orderId);
        assertThat(cancelledTransitions).isEqualTo(1);
        Integer jobRunsAfter = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM job_runs", Integer.class);
        assertThat(jobRunsAfter).isBetween(jobRunsBefore + 1, jobRunsBefore + 2);
        // Clean any RUNNING rows are impossible here because both runs finish; assert summary statuses.
        Integer nonFinalRuns = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM job_runs WHERE job_name = 'reservation-expiry' AND status NOT IN "
                        + "('SUCCEEDED', 'FAILED', 'SKIPPED')",
                Integer.class);
        assertThat(nonFinalRuns).isZero();
        assertThat(reference).startsWith("FAKE-");
    }
}
