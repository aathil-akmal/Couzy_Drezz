package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.json;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * Phase 4A admin fulfilment (Sections 7.14, 9.7, 10.6): ship converts
 * reservations to SALE, COD delivery requires collected cash, cancellation
 * releases stock and starts the right refund, and refused COD parcels record
 * RETURN movements only with the explicit exception flag.
 */
class AdminFulfilmentIntegrationTest extends AbstractPhase4IntegrationTest {

    @Test
    void ship_converts_reservation_to_sale_deliver_cod_and_record_offline_refund() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1000.00", 5);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "fulfil-cod");
        long addressId = createAddress(customer.accessToken(), "COD Buyer", "0771234567");
        JsonNode placed = placeCodOrder(customer.accessToken(), fixture.variantId(), 2, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        long orderRef = orderId(orderNumber);
        long paymentId = placed.get("payment").get("id").asLong();
        assertThat(placed.get("grandTotal").asString()).isEqualTo("2350.00");
        assertThat(placed.get("payment").get("provider").asString()).isEqualTo("COD");
        assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(5);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);
        assertThat(movementTypeCount(orderRef, "RESERVATION")).isEqualTo(1);

        // Validation: carrier and tracking number are required.
        MvcResult missingCarrier = postAdmin(
                admin.accessToken(), "/api/v1/admin/orders/" + orderNumber + "/ship", body("trackingNumber", "TRK-1"));
        assertError(missingCarrier, 400, "VALIDATION_FAILED");
        MvcResult missingTracking = postAdmin(
                admin.accessToken(), "/api/v1/admin/orders/" + orderNumber + "/ship", body("carrier", "DHL"));
        assertError(missingTracking, 400, "VALIDATION_FAILED");

        // Ship: PROCESSING -> SHIPPED, reservation becomes SALE atomically.
        JsonNode shipped = shipOrder(
                admin.accessToken(), orderNumber, "DHL", "TRK-100", "https://tracking.example/TRK-100");
        assertThat(shipped.get("status").asString()).isEqualTo("SHIPPED");
        assertThat(shipped.get("carrier").asString()).isEqualTo("DHL");
        assertThat(shipped.get("trackingNumber").asString()).isEqualTo("TRK-100");
        assertThat(shipped.get("trackingUrl").asString()).isEqualTo("https://tracking.example/TRK-100");
        assertThat(shipped.get("shippedAt").isNull()).isFalse();
        assertThat(shipped.get("statusHistory")).hasSize(2);
        assertThat(shipped.get("statusHistory").get(1).get("fromStatus").asString()).isEqualTo("PROCESSING");
        assertThat(shipped.get("statusHistory").get(1).get("toStatus").asString()).isEqualTo("SHIPPED");
        assertThat(shipped.get("statusHistory").get(1).get("changedByUserId").asLong()).isEqualTo(admin.userId());
        assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(3);
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(movementTypeCount(orderRef, "SALE")).isEqualTo(1);
        assertThat(movementCount(orderRef, "RESERVATION")).isEqualTo(1);
        JsonNode saleMovement = null;
        for (JsonNode movement : shipped.get("stockMovements")) {
            if ("SALE".equals(movement.get("type").asString())) {
                saleMovement = movement;
            }
        }
        assertThat(saleMovement).isNotNull();
        assertThat(saleMovement.get("onHandDelta").asInt()).isEqualTo(-2);
        assertThat(saleMovement.get("reservedDelta").asInt()).isEqualTo(-2);
        assertThat(saleMovement.get("actorUserId").asLong()).isEqualTo(admin.userId());
        assertThat(auditCount("ORDER_SHIPPED", "ORDER", orderRef)).isEqualTo(1);
        assertThat(latestAudit("ORDER_SHIPPED", "ORDER", orderRef).get("actor_user_id"))
                .isEqualTo(admin.userId());

        // Outbox row written in the same transaction, no secrets in payload.
        String shipDedup = "ORDER_SHIPPED:" + orderRef;
        assertThat(outboxCount(shipDedup)).isEqualTo(1);
        Map<String, Object> outbox = outboxRow(shipDedup);
        assertThat(outbox.get("template_code")).isEqualTo("ORDER_SHIPPED");
        assertThat(outbox.get("recipient")).isEqualTo(customer.email());
        assertThat(outbox.get("status")).isEqualTo("PENDING");
        String payload = String.valueOf(outbox.get("payload"));
        assertThat(payload).contains(orderNumber, "DHL", "TRK-100");
        assertThat(payload.toLowerCase()).doesNotContain("secret", "password", "token", "md5sig");

        // Exact replay is idempotent; different tracking details are a conflict.
        shipOrder(admin.accessToken(), orderNumber, "DHL", "TRK-100", "https://tracking.example/TRK-100");
        assertThat(movementTypeCount(orderRef, "SALE")).isEqualTo(1);
        assertThat(historyCount(orderRef, "PROCESSING", "SHIPPED")).isEqualTo(1);
        assertThat(auditCount("ORDER_SHIPPED", "ORDER", orderRef)).isEqualTo(1);
        assertThat(outboxCount(shipDedup)).isEqualTo(1);
        MvcResult differentTracking = postAdmin(
                admin.accessToken(),
                "/api/v1/admin/orders/" + orderNumber + "/ship",
                body("carrier", "DHL", "trackingNumber", "TRK-999"));
        assertError(differentTracking, 409, "INVALID_STATE_TRANSITION");

        // COD delivery requires explicit cash collection confirmation.
        assertError(deliverOrderRaw(admin.accessToken(), orderNumber, Map.of()), 400, "VALIDATION_FAILED");
        assertError(
                deliverOrderRaw(admin.accessToken(), orderNumber, Map.of("codCollected", false)),
                400,
                "VALIDATION_FAILED");
        assertThat(paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(adminOrder(admin.accessToken(), orderNumber).get("status").asString()).isEqualTo("SHIPPED");

        JsonNode delivered = deliverOrder(admin.accessToken(), orderNumber, true);
        assertThat(delivered.get("status").asString()).isEqualTo("DELIVERED");
        assertThat(delivered.get("deliveredAt").isNull()).isFalse();
        assertThat(delivered.get("statusHistory").get(2).get("fromStatus").asString()).isEqualTo("SHIPPED");
        assertThat(delivered.get("statusHistory").get(2).get("toStatus").asString()).isEqualTo("DELIVERED");
        assertThat(delivered.get("statusHistory").get(2).get("changedByUserId").asLong()).isEqualTo(admin.userId());
        assertThat(delivered.get("payments").get(0).get("status").asString()).isEqualTo("PAID");
        assertThat(delivered.get("payments").get(0).get("paidAt").isNull()).isFalse();
        assertThat(paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(auditCount("ORDER_DELIVERED", "ORDER", orderRef)).isEqualTo(1);
        assertError(
                deliverOrderRaw(admin.accessToken(), orderNumber, Map.of("codCollected", true)),
                409,
                "INVALID_STATE_TRANSITION");

        // Offline COD refund: Idempotency-Key and note are required; recorded as MANUAL/COMPLETED.
        String refundPath = "/api/v1/admin/payments/" + paymentId + "/refunds";
        assertError(
                postAdmin(admin.accessToken(), refundPath, body("reason", "Customer returned dress", "note", "Cash paid back")),
                400,
                "VALIDATION_FAILED");
        MvcResult missingNote = postAdminWithKey(
                admin.accessToken(), refundPath, key("cod-refund"), body("reason", "Customer returned dress"));
        assertError(missingNote, 400, "VALIDATION_FAILED");
        assertThat(refundCountForPayment(paymentId)).isZero();

        String codKey = key("cod-refund");
        MvcResult offline = postAdminWithKey(
                admin.accessToken(),
                refundPath,
                codKey,
                body("reason", "Customer returned dress", "note", "Cash paid back at the counter"));
        assertThat(offline.getResponse().getStatus()).isEqualTo(202);
        JsonNode offlineBody = parse(offline);
        assertThat(offlineBody.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(offlineBody.get("mode").asString()).isEqualTo("MANUAL");
        assertThat(offlineBody.get("origin").asString()).isEqualTo("ADMIN");
        assertThat(offlineBody.get("note").asString()).isEqualTo("Cash paid back at the counter");
        assertThat(offlineBody.get("requestedByUserId").asLong()).isEqualTo(admin.userId());
        assertThat(offlineBody.get("providerStatus").asString()).isEqualTo("OFFLINE_COD");
        long refundId = offlineBody.get("id").asLong();
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(refundCountForPayment(paymentId)).isEqualTo(1);
        assertThat(auditCount("REFUND_REQUESTED", "REFUND", refundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_CONFIRMED", "REFUND", refundId)).isEqualTo(1);
        assertThat(outboxCount("REFUND_COMPLETED:" + refundId)).isEqualTo(1);

        // Exact replay returns the same refund row and writes nothing more.
        MvcResult replay = postAdminWithKey(
                admin.accessToken(),
                refundPath,
                codKey,
                body("reason", "Customer returned dress", "note", "Cash paid back at the counter"));
        assertThat(replay.getResponse().getStatus()).isEqualTo(202);
        assertThat(parse(replay).get("id").asLong()).isEqualTo(refundId);
        assertThat(refundCountForPayment(paymentId)).isEqualTo(1);
        assertThat(outboxCount("REFUND_COMPLETED:" + refundId)).isEqualTo(1);
    }

    @Test
    void ship_is_blocked_when_the_stock_reservation_was_already_released() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "800.00", 4);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "fulfil-released");
        long addressId = createAddress(customer.accessToken(), "Released Buyer", "0771234567");
        JsonNode placed = placeCodOrder(customer.accessToken(), fixture.variantId(), 1, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        long orderRef = orderId(orderNumber);

        // Simulate a reservation that was released without cancelling the order.
        jdbcTemplate.update(
                "INSERT INTO inventory_movements "
                        + "(variant_id, order_id, type, on_hand_delta, reserved_delta, reason, created_at) "
                        + "VALUES (?, ?, 'RELEASE', 0, -1, 'Simulated expired reservation', UTC_TIMESTAMP(6))",
                fixture.variantId(),
                orderRef);
        jdbcTemplate.update(
                "UPDATE inventory SET quantity_reserved = 0 WHERE variant_id = ?", fixture.variantId());

        MvcResult blocked = postAdmin(
                admin.accessToken(),
                "/api/v1/admin/orders/" + orderNumber + "/ship",
                body("carrier", "DHL", "trackingNumber", "TRK-1"));
        assertError(blocked, 409, "INVALID_STATE_TRANSITION");
        assertThat(parse(blocked).get("detail").asString()).contains("reservation");
        assertThat(adminOrder(admin.accessToken(), orderNumber).get("status").asString()).isEqualTo("PROCESSING");
        assertThat(movementTypeCount(orderRef, "SALE")).isZero();
        assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(4);

        // Unpaid online orders are AWAITING_PAYMENT and cannot be shipped or delivered either.
        VariantFixture onlineFixture = createVariantFixture(admin.accessToken(), "900.00", 3);
        JsonNode online = placeOnlineOrder(customer.accessToken(), onlineFixture.variantId(), 1, addressId);
        String onlineNumber = online.get("orderNumber").asString();
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/orders/" + onlineNumber + "/ship",
                        body("carrier", "DHL", "trackingNumber", "TRK-2")),
                409,
                "INVALID_STATE_TRANSITION");
        assertError(
                deliverOrderRaw(admin.accessToken(), onlineNumber, Map.of("codCollected", true)),
                409,
                "INVALID_STATE_TRANSITION");
        assertThat(movementTypeCount(orderId(onlineNumber), "SALE")).isZero();
    }

    @Test
    void admin_cancel_releases_unpaid_online_and_cod_orders_with_history_audit_and_outbox() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "600.00", 6);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "admin-cancel");
        String token = customer.accessToken();
        long addressId = createAddress(token, "Cancel Buyer", "0771234567");

        // Unpaid online order: reason required, pending payment cancelled, reservation released.
        JsonNode online = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String onlineNumber = online.get("orderNumber").asString();
        long onlineOrderId = orderId(onlineNumber);
        long onlinePaymentId = online.get("payment").get("id").asLong();
        assertError(
                postAdmin(admin.accessToken(), "/api/v1/admin/orders/" + onlineNumber + "/cancel", Map.of()),
                400,
                "VALIDATION_FAILED");
        assertError(
                postAdmin(admin.accessToken(), "/api/v1/admin/orders/" + onlineNumber + "/cancel", body("reason", "  ")),
                400,
                "VALIDATION_FAILED");

        JsonNode cancelled = postAdminOk(
                admin.accessToken(),
                "/api/v1/admin/orders/" + onlineNumber + "/cancel",
                body("reason", "Customer asked to cancel"));
        assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancellationReason").asString()).isEqualTo("Customer asked to cancel");
        assertThat(cancelled.get("cancelledAt").isNull()).isFalse();
        assertThat(cancelled.get("payments").get(0).get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("refunds")).isEmpty();
        assertThat(paymentStatus(onlinePaymentId)).isEqualTo("CANCELLED");
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(movementCount(onlineOrderId, "RELEASE")).isEqualTo(1);
        assertThat(cancelled.get("statusHistory").get(1).get("fromStatus").asString()).isEqualTo("AWAITING_PAYMENT");
        assertThat(cancelled.get("statusHistory").get(1).get("toStatus").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("statusHistory").get(1).get("changedByUserId").asLong()).isEqualTo(admin.userId());
        assertThat(latestAudit("ORDER_CANCELLED", "ORDER", onlineOrderId).get("actor_user_id"))
                .isEqualTo(admin.userId());
        assertThat(outboxCount("ORDER_CANCELLED:" + onlineOrderId)).isEqualTo(1);
        assertThat(outboxRow("ORDER_CANCELLED:" + onlineOrderId).get("template_code")).isEqualTo("ORDER_CANCELLED");

        // Replaying the cancel is a conflict and releases nothing more.
        assertError(
                postAdmin(admin.accessToken(), "/api/v1/admin/orders/" + onlineNumber + "/cancel", body("reason", "Again")),
                409,
                "INVALID_STATE_TRANSITION");
        assertThat(movementCount(onlineOrderId, "RELEASE")).isEqualTo(1);
        assertThat(outboxCount("ORDER_CANCELLED:" + onlineOrderId)).isEqualTo(1);

        // COD PROCESSING order: cancels the pending COD payment and releases stock, no refund row.
        JsonNode cod = placeCodOrder(token, fixture.variantId(), 2, addressId);
        String codNumber = cod.get("orderNumber").asString();
        long codOrderId = orderId(codNumber);
        long codPaymentId = cod.get("payment").get("id").asLong();
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);
        JsonNode codCancelled = postAdminOk(
                admin.accessToken(),
                "/api/v1/admin/orders/" + codNumber + "/cancel",
                body("reason", "Out of stock at warehouse"));
        assertThat(codCancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(codCancelled.get("payments").get(0).get("status").asString()).isEqualTo("CANCELLED");
        assertThat(codCancelled.get("refunds")).isEmpty();
        assertThat(paymentStatus(codPaymentId)).isEqualTo("CANCELLED");
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(movementCount(codOrderId, "RELEASE")).isEqualTo(1);
        assertThat(auditCount("ORDER_CANCELLED", "ORDER", codOrderId)).isEqualTo(1);
        assertThat(outboxCount("ORDER_CANCELLED:" + codOrderId)).isEqualTo(1);

        // Cancellation from AWAITING_PAYMENT was already covered; cancelled orders cannot be shipped.
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/orders/" + codNumber + "/ship",
                        body("carrier", "DHL", "trackingNumber", "TRK-3")),
                409,
                "INVALID_STATE_TRANSITION");
    }

    @Test
    void paid_online_orders_cancelled_by_admin_or_customer_start_refunds_and_reach_refunded() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1500.00", 4);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "paid-cancel");
        String token = customer.accessToken();
        long addressId = createAddress(token, "Paid Buyer", "0771234567");

        // Admin cancel with the fake gateway scripted CONFIRMED settles immediately.
        JsonNode adminOrderPlaced = placeOnlineOrder(token, fixture.variantId(), 1, addressId);
        String adminOrderNumber = adminOrderPlaced.get("orderNumber").asString();
        long adminOrderId = orderId(adminOrderNumber);
        long adminPaymentId = adminOrderPlaced.get("payment").get("id").asLong();
        String adminReference = adminOrderPlaced.get("payment").get("providerReference").asString();
        payOnlineViaSimulate(token, adminOrderPlaced, "PROCESSING");
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(1);
        scriptRefundOutcome(admin.accessToken(), adminReference, "CONFIRMED");

        JsonNode adminCancelled = postAdminOk(
                admin.accessToken(),
                "/api/v1/admin/orders/" + adminOrderNumber + "/cancel",
                body("reason", "Item damaged before dispatch"));
        assertThat(adminCancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(adminCancelled.get("refunds")).hasSize(1);
        JsonNode adminRefund = adminCancelled.get("refunds").get(0);
        assertThat(adminRefund.get("origin").asString()).isEqualTo("ADMIN");
        assertThat(adminRefund.get("mode").asString()).isEqualTo("API");
        assertThat(adminRefund.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(adminRefund.get("providerStatus").asString()).isEqualTo("REFUNDED");
        assertThat(adminRefund.get("requestedByUserId").asLong()).isEqualTo(admin.userId());
        assertThat(adminRefund.get("amount").asString()).isEqualTo("1850.00");
        long adminRefundId = adminRefund.get("id").asLong();
        assertThat(adminCancelled.get("payments").get(0).get("status").asString()).isEqualTo("REFUNDED");
        assertThat(paymentStatus(adminPaymentId)).isEqualTo("REFUNDED");
        assertThat(refundRowById(adminRefundId).get("idempotency_key"))
                .isEqualTo("ORD-" + adminPaymentId + "-ADMIN");
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(movementCount(adminOrderId, "RELEASE")).isEqualTo(1);
        assertThat(auditCount("REFUND_REQUESTED", "REFUND", adminRefundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_ACCEPTED", "REFUND", adminRefundId)).isEqualTo(1);
        assertThat(auditCount("REFUND_CONFIRMED", "REFUND", adminRefundId)).isEqualTo(1);
        assertThat(outboxCount("REFUND_COMPLETED:" + adminRefundId)).isEqualTo(1);
        assertThat(outboxCount("ORDER_CANCELLED:" + adminOrderId)).isEqualTo(1);
        assertThat(latestAudit("ORDER_CANCELLED", "ORDER", adminOrderId).get("detail").toString())
                .contains("refundId");

        // Customer cancel with the same confirmed lifecycle reaches REFUNDED with CUSTOMER origin.
        JsonNode customerOrderPlaced = placeOnlineOrder(token, fixture.variantId(), 2, addressId);
        String customerOrderNumber = customerOrderPlaced.get("orderNumber").asString();
        long customerOrderId = orderId(customerOrderNumber);
        long customerPaymentId = customerOrderPlaced.get("payment").get("id").asLong();
        String customerReference = customerOrderPlaced.get("payment").get("providerReference").asString();
        payOnlineViaSimulate(token, customerOrderPlaced, "PROCESSING");
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);
        scriptRefundOutcome(admin.accessToken(), customerReference, "CONFIRMED");

        MvcResult customerCancel = mockMvc.perform(bearer(
                        post("/api/v1/account/orders/" + customerOrderNumber + "/cancel")
                                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                                .content(json(body("reason", "Changed my mind"))),
                        token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode customerCancelled = parse(customerCancel);
        assertThat(customerCancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(customerCancelled.get("payment").get("status").asString()).isEqualTo("REFUNDED");
        assertThat(paymentStatus(customerPaymentId)).isEqualTo("REFUNDED");
        long customerRefundId = refundIdByKey("ORD-" + customerPaymentId + "-CUSTOMER");
        Map<String, Object> customerRefundRow = refundRowById(customerRefundId);
        assertThat(customerRefundRow.get("origin")).isEqualTo("CUSTOMER");
        assertThat(customerRefundRow.get("status")).isEqualTo("COMPLETED");
        assertThat(customerRefundRow.get("requested_by_user_id")).isEqualTo(customer.userId());
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        assertThat(movementCount(customerOrderId, "RELEASE")).isEqualTo(1);
        assertThat(auditCount("REFUND_CONFIRMED", "REFUND", customerRefundId)).isEqualTo(1);
        assertThat(outboxCount("REFUND_COMPLETED:" + customerRefundId)).isEqualTo(1);

        // Customer sees tracking-free cancelled order with the refund recorded on the order detail.
        JsonNode detail = getOrder(token, customerOrderNumber);
        assertThat(detail.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(detail.get("payment").get("status").asString()).isEqualTo("REFUNDED");
        assertThat(detail.get("payment").get("refundedAt").isNull()).isFalse();
    }

    @Test
    void refused_cod_after_shipment_returns_stock_only_with_the_explicit_exception_flag() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "750.00", 5);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "refused-cod");
        long addressId = createAddress(customer.accessToken(), "Refused Buyer", "0771234567");
        JsonNode placed = placeCodOrder(customer.accessToken(), fixture.variantId(), 2, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        long orderRef = orderId(orderNumber);
        long paymentId = placed.get("payment").get("id").asLong();

        // The refused-COD flag is not accepted before shipment.
        MvcResult tooEarly = postAdmin(
                admin.accessToken(),
                "/api/v1/admin/orders/" + orderNumber + "/cancel",
                body("reason", "Refused", "refusedCod", true));
        assertError(tooEarly, 409, "INVALID_STATE_TRANSITION");

        shipOrder(admin.accessToken(), orderNumber, "Pronto", "PRN-200", null);
        assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(3);
        assertThat(reservedForVariant(fixture.variantId())).isZero();

        // Normal admin cancel does not apply after shipment (Section 7.14 state machine).
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/orders/" + orderNumber + "/cancel",
                        body("reason", "Refused at door")),
                409,
                "INVALID_STATE_TRANSITION");
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/orders/" + orderNumber + "/cancel",
                        body("reason", "Refused at door", "refusedCod", false)),
                409,
                "INVALID_STATE_TRANSITION");
        assertThat(adminOrder(admin.accessToken(), orderNumber).get("status").asString()).isEqualTo("SHIPPED");

        // Section 9.7 exception with refusedCod=true: CANCELLED + RETURN movement.
        JsonNode refused = postAdminOk(
                admin.accessToken(),
                "/api/v1/admin/orders/" + orderNumber + "/cancel",
                body("reason", "Customer refused at the door", "refusedCod", true));
        assertThat(refused.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(refused.get("cancellationReason").asString()).isEqualTo("Customer refused at the door");
        assertThat(movementTypeCount(orderRef, "RETURN")).isEqualTo(1);
        assertThat(movementTypeCount(orderRef, "SALE")).isEqualTo(1);
        assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(5);
        assertThat(reservedForVariant(fixture.variantId())).isZero();
        Map<String, Object> returnRow = jdbcTemplate.queryForMap(
                "SELECT on_hand_delta, reserved_delta, actor_user_id FROM inventory_movements "
                        + "WHERE order_id = ? AND type = 'RETURN'",
                orderRef);
        assertThat(((Number) returnRow.get("on_hand_delta")).intValue()).isEqualTo(2);
        assertThat(((Number) returnRow.get("reserved_delta")).intValue()).isZero();
        assertThat(((Number) returnRow.get("actor_user_id")).longValue()).isEqualTo(admin.userId());
        assertThat(refused.get("payments").get(0).get("status").asString()).isEqualTo("CANCELLED");
        assertThat(paymentStatus(paymentId)).isEqualTo("CANCELLED");
        assertThat(refused.get("refunds")).isEmpty();
        assertThat(refused.get("statusHistory").get(2).get("fromStatus").asString()).isEqualTo("SHIPPED");
        assertThat(refused.get("statusHistory").get(2).get("toStatus").asString()).isEqualTo("CANCELLED");
        assertThat(latestAudit("ORDER_CANCELLED", "ORDER", orderRef).get("detail").toString())
                .contains("refusedCodAfterShipment");
        assertThat(outboxCount("ORDER_CANCELLED:" + orderRef)).isEqualTo(1);

        // A delivered COD order cannot be cancelled even with the refused flag; the dedicated
        // offline refund path is used after delivery instead.
        VariantFixture deliveredFixture = createVariantFixture(admin.accessToken(), "500.00", 3);
        JsonNode deliveredPlaced = placeCodOrder(customer.accessToken(), deliveredFixture.variantId(), 1, addressId);
        String deliveredNumber = deliveredPlaced.get("orderNumber").asString();
        shipOrder(admin.accessToken(), deliveredNumber, "Pronto", "PRN-201", null);
        deliverOrder(admin.accessToken(), deliveredNumber, true);
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/orders/" + deliveredNumber + "/cancel",
                        body("reason", "Returned after delivery", "refusedCod", true)),
                409,
                "INVALID_STATE_TRANSITION");
        assertError(
                postAdmin(
                        admin.accessToken(),
                        "/api/v1/admin/orders/" + deliveredNumber + "/cancel",
                        body("reason", "Returned after delivery")),
                409,
                "INVALID_STATE_TRANSITION");
    }

    @Test
    void paid_online_order_ships_and_delivers_without_cash_and_writes_order_lifecycle_outbox() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "2000.00", 4);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "online-fulfil");
        long addressId = createAddress(customer.accessToken(), "Online Buyer", "0771234567");
        JsonNode placed = placeOnlineOrder(customer.accessToken(), fixture.variantId(), 1, addressId);
        String orderNumber = placed.get("orderNumber").asString();
        long orderRef = orderId(orderNumber);
        long paymentId = placed.get("payment").get("id").asLong();
        String reference = placed.get("payment").get("providerReference").asString();
        payOnlineViaSimulate(customer.accessToken(), placed, "PROCESSING");

        // Order placed and payment confirmed outbox rows exist with safe payloads.
        assertThat(outboxCount("ORDER_PLACED:" + orderRef)).isEqualTo(1);
        assertThat(outboxRow("ORDER_PLACED:" + orderRef).get("template_code")).isEqualTo("ORDER_PLACED");
        assertThat(outboxCount("PAYMENT_CONFIRMED:" + paymentId)).isEqualTo(1);
        Map<String, Object> confirmed = outboxRow("PAYMENT_CONFIRMED:" + paymentId);
        String confirmedPayload = String.valueOf(confirmed.get("payload"));
        assertThat(confirmedPayload).contains(orderNumber, reference, "2350.00", "LKR");
        assertThat(confirmedPayload.toLowerCase()).doesNotContain("secret", "password", "token", "md5sig");

        // Deliver before ship is a conflict.
        assertError(
                deliverOrderRaw(admin.accessToken(), orderNumber, Map.of()),
                409,
                "INVALID_STATE_TRANSITION");

        JsonNode shipped = shipOrder(admin.accessToken(), orderNumber, "FedEx", "FDX-1", null);
        assertThat(shipped.get("status").asString()).isEqualTo("SHIPPED");
        assertThat(shipped.get("trackingUrl").isNull()).isTrue();
        assertThat(movementTypeCount(orderRef, "SALE")).isEqualTo(1);
        assertThat(inventoryOnHand(fixture.variantId())).isEqualTo(3);
        assertThat(reservedForVariant(fixture.variantId())).isZero();

        // Online delivery needs no cash confirmation; an empty body is accepted.
        MvcResult deliverResult = deliverOrderRaw(admin.accessToken(), orderNumber, null);
        assertThat(deliverResult.getResponse().getStatus())
                .as(parse(deliverResult).toString())
                .isEqualTo(200);
        JsonNode delivered = parse(deliverResult);
        assertThat(delivered.get("status").asString()).isEqualTo("DELIVERED");
        assertThat(delivered.get("deliveredAt").isNull()).isFalse();
        assertThat(paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(delivered.get("payments").get(0).get("status").asString()).isEqualTo("PAID");
        assertThat(delivered.get("statusHistory").get(3).get("note").asString())
                .contains("online payment was already PAID");
        assertThat(auditCount("ORDER_DELIVERED", "ORDER", orderRef)).isEqualTo(1);
    }
}
