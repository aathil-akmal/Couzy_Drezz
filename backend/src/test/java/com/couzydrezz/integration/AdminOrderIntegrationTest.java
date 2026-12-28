package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

class AdminOrderIntegrationTest extends AbstractPhase3IntegrationTest {

    @Test
    void admin_queue_defaults_to_processing_oldest_first_supports_filters_sorting_and_paging_and_detail_is_complete()
            throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String adminToken = admin.accessToken();
        VariantFixture fifi = createVariantFixture(adminToken, "500.00", 20);
        VariantFixture thousand = createVariantFixture(adminToken, "1000.00", 20);
        VariantFixture eightHundred = createVariantFixture(adminToken, "800.00", 20);
        VariantFixture threeHundred = createVariantFixture(adminToken, "300.00", 20);

        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "adminq");
        TestSupport.CustomerSession stranger = registerCustomer(mockMvc, "adminq-stranger");
        String token = customer.accessToken();
        long addressId = createAddress(token, "Admin Q Buyer", "0771234567");

        addToCart(token, fifi.variantId(), 1);
        String order1 = placeOrder(token, "admin-q-1", addressId, null, "COD").get("orderNumber").asString();
        addToCart(token, thousand.variantId(), 1);
        String order2 = placeOrder(token, "admin-q-2", addressId, null, "COD").get("orderNumber").asString();
        addToCart(token, eightHundred.variantId(), 1);
        JsonNode onlineOrder = placeOrder(token, "admin-q-3", addressId, null, "ONLINE");
        String order3 = onlineOrder.get("orderNumber").asString();
        addToCart(token, threeHundred.variantId(), 1);
        String order4 = placeOrder(token, "admin-q-4", addressId, null, "COD").get("orderNumber").asString();
        mockMvc.perform(bearer(post("/api/v1/account/orders/" + order4 + "/cancel"), token))
                .andExpect(status().isOk());

        String base = "/api/v1/admin/orders?q=" + customer.email();

        // Default queue: PROCESSING only, oldest first.
        JsonNode defaultQueue = getJson(adminToken, base);
        assertThat(defaultQueue.get("totalItems").asLong()).isEqualTo(2);
        assertThat(defaultQueue.get("items")).hasSize(2);
        assertThat(defaultQueue.get("items").get(0).get("orderNumber").asString()).isEqualTo(order1);
        assertThat(defaultQueue.get("items").get(1).get("orderNumber").asString()).isEqualTo(order2);
        JsonNode firstSummary = defaultQueue.get("items").get(0);
        assertThat(firstSummary.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(firstSummary.get("paymentMethod").asString()).isEqualTo("COD");
        assertThat(firstSummary.get("grandTotal").asString()).isEqualTo("850.00");
        assertThat(firstSummary.get("totalQuantity").asInt()).isEqualTo(1);
        assertThat(firstSummary.get("userId").asLong()).isEqualTo(customer.userId());
        assertThat(firstSummary.get("customerEmail").asString()).isEqualTo(customer.email());
        assertThat(firstSummary.get("customerName").asString()).isEqualTo("Test Customer");

        // Status filters: ALL, CANCELLED, AWAITING_PAYMENT.
        JsonNode all = getJson(adminToken, base + "&status=ALL");
        assertThat(all.get("totalItems").asLong()).isEqualTo(4);
        assertThat(all.get("items").get(0).get("orderNumber").asString()).isEqualTo(order1);
        assertThat(all.get("items").get(1).get("orderNumber").asString()).isEqualTo(order2);
        assertThat(all.get("items").get(2).get("orderNumber").asString()).isEqualTo(order3);
        assertThat(all.get("items").get(3).get("orderNumber").asString()).isEqualTo(order4);
        JsonNode cancelled = getJson(adminToken, base + "&status=CANCELLED");
        assertThat(cancelled.get("totalItems").asLong()).isEqualTo(1);
        assertThat(cancelled.get("items").get(0).get("orderNumber").asString()).isEqualTo(order4);
        JsonNode awaiting = getJson(adminToken, base + "&status=AWAITING_PAYMENT");
        assertThat(awaiting.get("totalItems").asLong()).isEqualTo(1);
        assertThat(awaiting.get("items").get(0).get("orderNumber").asString()).isEqualTo(order3);

        // Payment method filter.
        JsonNode onlineOnly = getJson(adminToken, base + "&status=ALL&paymentMethod=ONLINE");
        assertThat(onlineOnly.get("totalItems").asLong()).isEqualTo(1);
        assertThat(onlineOnly.get("items").get(0).get("orderNumber").asString()).isEqualTo(order3);
        JsonNode codOnly = getJson(adminToken, base + "&status=ALL&paymentMethod=COD");
        assertThat(codOnly.get("totalItems").asLong()).isEqualTo(3);

        // Sorting.
        JsonNode newest = getJson(adminToken, base + "&status=ALL&sort=newest");
        assertThat(newest.get("items").get(0).get("orderNumber").asString()).isEqualTo(order4);
        assertThat(newest.get("items").get(3).get("orderNumber").asString()).isEqualTo(order1);
        JsonNode totalDesc = getJson(adminToken, base + "&status=ALL&sort=total_desc");
        assertThat(totalDesc.get("items").get(0).get("orderNumber").asString()).isEqualTo(order2);
        assertThat(totalDesc.get("items").get(1).get("orderNumber").asString()).isEqualTo(order3);
        assertThat(totalDesc.get("items").get(2).get("orderNumber").asString()).isEqualTo(order1);
        assertThat(totalDesc.get("items").get(3).get("orderNumber").asString()).isEqualTo(order4);

        // Search by order number substring and by customer email substring.
        JsonNode byOrder = getJson(adminToken, "/api/v1/admin/orders?status=ALL&q=" + order2);
        assertThat(byOrder.get("totalItems").asLong()).isEqualTo(1);
        assertThat(byOrder.get("items").get(0).get("orderNumber").asString()).isEqualTo(order2);
        String emailPrefix = customer.email().substring(0, customer.email().indexOf('@'));
        JsonNode byEmail = getJson(adminToken, "/api/v1/admin/orders?status=ALL&q=" + emailPrefix);
        assertThat(byEmail.get("totalItems").asLong()).isEqualTo(4);
        assertThat(byEmail.get("items")).hasSize(4);

        // Date filters (UTC day boundaries for yyyy-MM-dd and ISO instants).
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        String tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1).toString();
        String yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1).toString();
        assertThat(getJson(adminToken, base + "&status=ALL&from=" + today + "&to=" + today)
                        .get("totalItems")
                        .asLong())
                .isEqualTo(4);
        assertThat(getJson(adminToken, base + "&status=ALL&from=" + tomorrow)
                        .get("totalItems")
                        .asLong())
                .isZero();
        assertThat(getJson(adminToken, base + "&status=ALL&to=" + yesterday)
                        .get("totalItems")
                        .asLong())
                .isZero();
        assertThat(getJson(adminToken, base + "&status=ALL&from=" + today + "T00:00:00Z")
                        .get("totalItems")
                        .asLong())
                .isEqualTo(4);

        // Paging (1-based).
        JsonNode page2 = getJson(adminToken, base + "&status=ALL&page=2&pageSize=1");
        assertThat(page2.get("page").asInt()).isEqualTo(2);
        assertThat(page2.get("pageSize").asInt()).isEqualTo(1);
        assertThat(page2.get("totalItems").asLong()).isEqualTo(4);
        assertThat(page2.get("totalPages").asInt()).isEqualTo(4);
        assertThat(page2.get("items")).hasSize(1);
        assertThat(page2.get("items").get(0).get("orderNumber").asString()).isEqualTo(order2);

        // Validation failures return 400 VALIDATION_FAILED.
        for (String bad : new String[] {
            base + "&status=BOGUS",
            base + "&status=ALL&paymentMethod=BOGUS",
            base + "&status=ALL&sort=bogus",
            base + "&status=ALL&from=not-a-date",
            base + "&status=ALL&from=" + tomorrow + "&to=" + yesterday,
            base + "&page=0",
            base + "&pageSize=101"
        }) {
            MvcResult result = mockMvc.perform(bearer(get(bad), adminToken)).andReturn();
            assertThat(result.getResponse().getStatus()).as(bad).isEqualTo(400);
            assertThat(parse(result).get("code").asString()).isEqualTo("VALIDATION_FAILED");
        }

        // Detail: customer summary, addresses, items, payments, history and stock movements.
        JsonNode detail = getJson(adminToken, "/api/v1/admin/orders/" + order1);
        assertThat(detail.get("orderNumber").asString()).isEqualTo(order1);
        assertThat(detail.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(detail.get("customer").get("userId").asLong()).isEqualTo(customer.userId());
        assertThat(detail.get("customer").get("email").asString()).isEqualTo(customer.email());
        assertThat(detail.get("shippingAddress").get("recipientName").asString()).isEqualTo("Admin Q Buyer");
        assertThat(detail.get("billingAddress").isNull()).isTrue();
        assertThat(detail.get("items")).hasSize(1);
        assertThat(detail.get("items").get(0).get("unitPrice").asString()).isEqualTo("500.00");
        assertThat(detail.get("items").get(0).get("quantity").asInt()).isEqualTo(1);
        assertThat(detail.get("payments")).hasSize(1);
        assertThat(detail.get("payments").get(0).get("provider").asString()).isEqualTo("COD");
        assertThat(detail.get("payments").get(0).get("status").asString()).isEqualTo("PENDING");
        assertThat(detail.get("payments").get(0).get("amount").asString()).isEqualTo("850.00");
        assertThat(detail.get("statusHistory")).hasSize(1);
        assertThat(detail.get("statusHistory").get(0).get("toStatus").asString()).isEqualTo("PROCESSING");
        assertThat(detail.get("stockMovements")).hasSize(1);
        assertThat(detail.get("stockMovements").get(0).get("type").asString()).isEqualTo("RESERVATION");
        assertThat(detail.get("stockMovements").get(0).get("variantId").asLong())
                .isEqualTo(fifi.variantId());

        JsonNode onlineDetail = getJson(adminToken, "/api/v1/admin/orders/" + order3);
        assertThat(onlineDetail.get("status").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(onlineDetail.get("payments")).hasSize(1);
        assertThat(onlineDetail.get("payments").get(0).get("provider").asString()).isEqualTo("FAKE");
        assertThat(onlineDetail.get("payments").get(0).get("status").asString()).isEqualTo("PENDING");
        assertThat(onlineDetail.get("payments").get(0).get("redirectUrl").asString())
                .startsWith("http://localhost:5173/fake-gateway?order=" + order3);
        assertThat(onlineDetail.get("statusHistory").get(0).get("toStatus").asString())
                .isEqualTo("AWAITING_PAYMENT");

        // Unknown order is 404; customer tokens are forbidden on admin endpoints; foreign orders are 404.
        MvcResult missing = mockMvc.perform(bearer(get("/api/v1/admin/orders/CD-NOPE"), adminToken)).andReturn();
        assertThat(missing.getResponse().getStatus()).isEqualTo(404);
        assertThat(parse(missing).get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(mockMvc.perform(bearer(get("/api/v1/admin/orders"), token))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(403);
        assertThat(mockMvc.perform(bearer(get("/api/v1/admin/orders/" + order1), token))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(403);
        assertThat(mockMvc.perform(bearer(get("/api/v1/account/orders/" + order1), stranger.accessToken()))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(404);
        assertThat(getJson(stranger.accessToken(), "/api/v1/account/orders")
                        .get("totalItems")
                        .asLong())
                .isZero();
    }
}
