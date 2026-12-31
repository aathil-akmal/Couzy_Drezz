package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.support.TestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * Phase 4A admin payment monitoring list and detail (Sections 7.15 and 9.8):
 * status/provider/date/q filters, stuck and refund-pending flags, escaped
 * search, validation and detail composition.
 */
class AdminPaymentsQueryIntegrationTest extends AbstractPhase4IntegrationTest {

    @Test
    void payment_list_filters_flags_search_and_validation_with_detail_views() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "500.00", 10);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "payments-list");
        String token = customer.accessToken();
        long addressId = createAddress(token, "List Buyer", "0771234567");

        // A: pending attempt aged past the five-minute sweep threshold -> stuck.
        JsonNode agedPlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        long agedPaymentId = agedPlaced.get("payment").get("id").asLong();
        String agedReference = agedPlaced.get("payment").get("providerReference").asString();
        String agedOrderNumber = agedPlaced.get("orderNumber").asString();
        jdbcTemplate.update(
                "UPDATE payments SET created_at = DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 10 MINUTE) WHERE id = ?",
                agedPaymentId);

        // B: fresh pending attempt -> not stuck.
        JsonNode freshPlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        long freshPaymentId = freshPlaced.get("payment").get("id").asLong();
        String freshReference = freshPlaced.get("payment").get("providerReference").asString();

        // C: paid attempt converted to REFUND_PENDING through an accepted API refund.
        JsonNode paidPlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String paidOrderNumber = paidPlaced.get("orderNumber").asString();
        long paidPaymentId = paidPlaced.get("payment").get("id").asLong();
        String paidReference = paidPlaced.get("payment").get("providerReference").asString();
        payOnlineViaSimulate(token, paidPlaced, "PROCESSING");
        MvcResult pendingRefund = postAdminWithKey(
                admin.accessToken(),
                "/api/v1/admin/payments/" + paidPaymentId + "/refunds",
                key("list-refund"),
                com.couzydrezz.support.TestSupport.body("reason", "Customer changed mind"));
        assertThat(pendingRefund.getResponse().getStatus()).isEqualTo(202);
        assertThat(paymentStatus(paidPaymentId)).isEqualTo("REFUND_PENDING");

        // D: COD pending payment for provider filtering.
        JsonNode codPlaced = placeCodOrder(token, fixture.variantId(), 1, addressId);
        long codPaymentId = codPlaced.get("payment").get("id").asLong();

        // q matches provider reference (case-insensitive) and order number fragments.
        JsonNode byReference = getJson(
                admin.accessToken(),
                "/api/v1/admin/payments?q=" + agedReference.toLowerCase() + "&pageSize=100");
        assertThat(byReference.get("items").toString()).contains("\"id\":" + agedPaymentId);
        for (JsonNode item : byReference.get("items")) {
            assertThat(item.get("providerReference").asString().toLowerCase()).contains(agedReference.toLowerCase());
        }
        JsonNode byOrderNumber = getJson(
                admin.accessToken(), "/api/v1/admin/payments?q=" + freshPlaced.get("orderNumber").asString());
        assertThat(byOrderNumber.get("items")).hasSize(1);
        assertThat(byOrderNumber.get("items").get(0).get("id").asLong()).isEqualTo(freshPaymentId);
        JsonNode byOrderFragment = getJson(
                admin.accessToken(), "/api/v1/admin/payments?q=" + paidOrderNumber.substring(3, 12));
        assertThat(byOrderFragment.get("items").toString()).contains("\"id\":" + paidPaymentId);
        // LIKE wildcards are escaped, not treated as match-all patterns.
        JsonNode wildcard = getJson(admin.accessToken(), "/api/v1/admin/payments?q=%25");
        assertThat(wildcard.get("items")).isEmpty();
        JsonNode underscore = getJson(admin.accessToken(), "/api/v1/admin/payments?q=_");
        assertThat(underscore.get("items")).isEmpty();

        // stuck=true returns only aged PENDING or aged REFUND_PENDING rows with the flag set.
        JsonNode stuckList = getJson(admin.accessToken(), "/api/v1/admin/payments?stuck=true&pageSize=100");
        assertThat(ids(stuckList)).contains(agedPaymentId).doesNotContain(freshPaymentId);
        for (JsonNode item : stuckList.get("items")) {
            assertThat(item.get("stuck").asBoolean()).isTrue();
        }
        // A fresh pending attempt is not stuck in detail either.
        JsonNode agedDetail = adminPayment(admin.accessToken(), agedPaymentId);
        assertThat(agedDetail.get("stuck").asBoolean()).isTrue();
        assertThat(agedDetail.get("refundPending").asBoolean()).isFalse();
        assertThat(agedDetail.get("refunds")).isEmpty();
        assertThat(agedDetail.get("events")).isEmpty();
        assertThat(agedDetail.get("order").get("orderNumber").asString()).isEqualTo(agedOrderNumber);
        JsonNode freshDetail = adminPayment(admin.accessToken(), freshPaymentId);
        assertThat(freshDetail.get("stuck").asBoolean()).isFalse();

        // refund-pending true (both parameter spellings) returns REFUND_PENDING rows only.
        for (String parameter : new String[] {"refundPending=true", "refund-pending=true"}) {
            JsonNode refundPendingList = getJson(
                    admin.accessToken(), "/api/v1/admin/payments?" + parameter + "&pageSize=100");
            assertThat(ids(refundPendingList)).contains(paidPaymentId).doesNotContain(freshPaymentId);
            for (JsonNode item : refundPendingList.get("items")) {
                assertThat(item.get("status").asString()).isEqualTo("REFUND_PENDING");
                assertThat(item.get("refundPending").asBoolean()).isTrue();
                assertThat(item.get("chargeback").asBoolean()).isFalse();
            }
        }
        JsonNode refundPendingDetail = adminPayment(admin.accessToken(), paidPaymentId);
        assertThat(refundPendingDetail.get("status").asString()).isEqualTo("REFUND_PENDING");
        assertThat(refundPendingDetail.get("refundPending").asBoolean()).isTrue();
        assertThat(refundPendingDetail.get("stuck").asBoolean()).isFalse();
        assertThat(refundPendingDetail.get("refunds")).hasSize(1);
        assertThat(refundPendingDetail.get("refunds").get(0).get("origin").asString()).isEqualTo("ADMIN");
        assertThat(refundPendingDetail.get("order").get("orderNumber").asString()).isEqualTo(paidOrderNumber);
        assertThat(refundPendingDetail.get("attempts")).hasSize(1);
        assertThat(refundPendingDetail.get("events")).hasSize(1);
        assertThat(refundPendingDetail.get("providerRefundReference").asString()).startsWith("FAKE-RF-");

        // flag=false and no flags behave as no filter.
        JsonNode notStuck = getJson(admin.accessToken(), "/api/v1/admin/payments?stuck=false&pageSize=100");
        assertThat(notStuck.get("totalItems").asLong()).isGreaterThanOrEqualTo(stuckList.get("totalItems").asLong());

        // status and provider filters combine. Earlier test classes share the
        // database, so assert this test's own settled payment via its reference
        // instead of assuming the filtered list only contains local rows.
        JsonNode settledPlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String settledReference = settledPlaced.get("payment").get("providerReference").asString();
        payOnlineViaSimulate(token, settledPlaced, "PROCESSING");
        JsonNode paidList = getJson(admin.accessToken(), "/api/v1/admin/payments?status=PAID&provider=FAKE&pageSize=100");
        assertThat(ids(paidList)).doesNotContain(paidPaymentId);
        for (JsonNode item : paidList.get("items")) {
            assertThat(item.get("status").asString()).isEqualTo("PAID");
            assertThat(item.get("provider").asString()).isEqualTo("FAKE");
            assertThat(item.get("providerReference").asString()).startsWith("FAKE-");
            assertThat(item.get("currency").asString()).isEqualTo("LKR");
        }
        JsonNode settledList = getJson(
                admin.accessToken(),
                "/api/v1/admin/payments?status=PAID&provider=FAKE&q=" + settledReference + "&pageSize=100");
        assertThat(settledList.get("items")).hasSize(1);
        assertThat(settledList.get("items").get(0).get("id").asLong())
                .isEqualTo(settledPlaced.get("payment").get("id").asLong());
        assertThat(settledList.get("items").get(0).get("amount").asString()).isEqualTo("850.00");
        JsonNode codList = getJson(admin.accessToken(), "/api/v1/admin/payments?provider=COD&pageSize=100");
        assertThat(codList.get("items").toString()).contains("\"id\":" + codPaymentId);
        for (JsonNode item : codList.get("items")) {
            assertThat(item.get("provider").asString()).isEqualTo("COD");
            assertThat(item.get("providerReference").isNull()).isTrue();
        }
        JsonNode codDetail = adminPayment(admin.accessToken(), codPaymentId);
        assertThat(codDetail.get("provider").asString()).isEqualTo("COD");
        assertThat(codDetail.get("status").asString()).isEqualTo("PENDING");
        assertThat(codDetail.get("order").get("paymentMethod").asString()).isEqualTo("COD");
        assertThat(codDetail.get("events")).isEmpty();

        // Date filters accept yyyy-MM-dd and ISO instants and reject inverted ranges.
        getJson(admin.accessToken(), "/api/v1/admin/payments?from=2000-01-01&to=2999-12-31&pageSize=100");
        getJson(admin.accessToken(),
                "/api/v1/admin/payments?from=2000-01-01T00:00:00Z&to=2999-12-31T23:59:59Z&pageSize=100");
        JsonNode future = getJson(admin.accessToken(), "/api/v1/admin/payments?from=2999-01-01&to=2999-12-31");
        assertThat(future.get("items")).isEmpty();

        // Validation failures.
        assertError(
                performJson("GET", "/api/v1/admin/payments?status=NOPE", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/payments?provider=bad%20provider", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/payments?from=not-a-date", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/payments?from=2026-12-31&to=2026-12-01", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/payments?page=0", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertError(
                performJson("GET", "/api/v1/admin/payments?pageSize=101", admin.accessToken(), null, 400),
                400,
                "VALIDATION_FAILED");
        assertThat(freshReference).startsWith("FAKE-");
    }

    private static java.util.List<Long> ids(JsonNode page) {
        java.util.List<Long> ids = new java.util.ArrayList<>();
        for (JsonNode item : page.get("items")) {
            ids.add(item.get("id").asLong());
        }
        return ids;
    }
}
