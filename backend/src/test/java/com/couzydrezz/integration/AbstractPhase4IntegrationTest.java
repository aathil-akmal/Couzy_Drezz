package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.json;
import static com.couzydrezz.support.TestSupport.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.couzydrezz.payment.gateway.PayHereSignature;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/** Shared helpers for Phase 4A admin fulfilment, payment, refund and job integration tests. */
abstract class AbstractPhase4IntegrationTest extends AbstractPhase3IntegrationTest {

    protected static final String FAKE_MERCHANT_ID = "1220000";
    protected static final String FAKE_MERCHANT_SECRET = "test-fake-merchant-secret";

    protected static String key(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    protected static String signedNotification(
            String orderNumber, String reference, String amount, String statusCode) {
        return signedNotification(orderNumber, reference, amount, statusCode, "VISA", "Simulated notification");
    }

    protected static String signedNotification(
            String orderNumber,
            String reference,
            String amount,
            String statusCode,
            String method,
            String statusMessage) {
        String signature = PayHereSignature.notifySignature(
                FAKE_MERCHANT_ID, FAKE_MERCHANT_SECRET, orderNumber, amount, "LKR", statusCode);
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("merchant_id", FAKE_MERCHANT_ID);
        fields.put("order_id", orderNumber);
        fields.put("payment_id", reference);
        fields.put("payhere_amount", amount);
        fields.put("payhere_currency", "LKR");
        fields.put("status_code", statusCode);
        fields.put("md5sig", signature);
        fields.put("method", method);
        fields.put("status_message", statusMessage);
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

    protected MvcResult postAdmin(String token, String path, Map<String, ?> body) throws Exception {
        return postAdminWithKey(token, path, null, body);
    }

    protected MvcResult postAdminWithKey(
            String token, String path, String idempotencyKey, Map<String, ?> body) throws Exception {
        MockHttpServletRequestBuilder builder = post(path);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json(body));
        }
        if (idempotencyKey != null) {
            builder.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(bearer(builder, token)).andReturn();
    }

    protected JsonNode postAdminOk(String token, String path, Map<String, ?> body) throws Exception {
        MvcResult result = postAdmin(token, path, body);
        assertThat(result.getResponse().getStatus())
                .as(parse(result).toString())
                .isEqualTo(200);
        return parse(result);
    }

    protected JsonNode shipOrder(String adminToken, String orderNumber, String carrier, String trackingNumber, String trackingUrl)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("carrier", carrier);
        payload.put("trackingNumber", trackingNumber);
        if (trackingUrl != null) {
            payload.put("trackingUrl", trackingUrl);
        }
        return postAdminOk(adminToken, "/api/v1/admin/orders/" + orderNumber + "/ship", payload);
    }

    protected MvcResult deliverOrderRaw(String adminToken, String orderNumber, Map<String, ?> body) throws Exception {
        return postAdmin(adminToken, "/api/v1/admin/orders/" + orderNumber + "/deliver", body);
    }

    protected JsonNode deliverOrder(String adminToken, String orderNumber, Boolean codCollected) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (codCollected != null) {
            payload.put("codCollected", codCollected);
        }
        return postAdminOk(adminToken, "/api/v1/admin/orders/" + orderNumber + "/deliver", payload);
    }

    protected JsonNode adminOrder(String adminToken, String orderNumber) throws Exception {
        return getJson(adminToken, "/api/v1/admin/orders/" + orderNumber);
    }

    protected JsonNode adminPayment(String adminToken, long paymentId) throws Exception {
        return getJson(adminToken, "/api/v1/admin/payments/" + paymentId);
    }

    protected JsonNode adminRefund(String adminToken, long refundId) throws Exception {
        return getJson(adminToken, "/api/v1/admin/refunds/" + refundId);
    }

    protected void scriptRefundOutcome(String adminToken, String paymentReference, String outcome) throws Exception {
        postAdminOk(
                adminToken,
                "/api/v1/fake-gateway/refunds/" + paymentReference + "/outcome",
                Map.of("outcome", outcome));
    }

    protected void confirmFakeRefund(String adminToken, String paymentReference) throws Exception {
        postAdminOk(adminToken, "/api/v1/fake-gateway/refunds/" + paymentReference + "/confirm", null);
    }

    protected void scriptPaymentStatus(String adminToken, String paymentReference, String outcome) throws Exception {
        postAdminOk(
                adminToken,
                "/api/v1/fake-gateway/payments/" + paymentReference + "/status",
                Map.of("outcome", outcome));
    }

    protected JsonNode placeCodOrder(String customerToken, long variantId, int quantity, long addressId)
            throws Exception {
        addToCart(customerToken, variantId, quantity);
        return placeOrder(customerToken, key("fulfil-cod"), addressId, null, "COD");
    }

    protected JsonNode placeOnlineOrder(String customerToken, long variantId, int quantity, long addressId)
            throws Exception {
        addToCart(customerToken, variantId, quantity);
        return placeOrder(customerToken, key("pay-online"), addressId, null, "ONLINE");
    }

    protected void payOnlineViaSimulate(String customerToken, JsonNode placed, String expectedOrderStatus) throws Exception {
        String reference = placed.get("payment").get("providerReference").asString();
        JsonNode simulated = simulateGatewayOk(customerToken, reference, "SUCCESS");
        assertThat(simulated.get("orderStatus").asString()).isEqualTo(expectedOrderStatus);
    }

    protected String paymentStatus(long paymentId) {
        return jdbcTemplate.queryForObject("SELECT status FROM payments WHERE id = ?", String.class, paymentId);
    }

    protected String refundStatus(long refundId) {
        return jdbcTemplate.queryForObject("SELECT status FROM refunds WHERE id = ?", String.class, refundId);
    }

    protected long refundIdByKey(String refundKey) {
        Long id = jdbcTemplate.queryForObject(
                "SELECT id FROM refunds WHERE idempotency_key = ?", Long.class, refundKey);
        return id == null ? 0 : id;
    }

    protected Map<String, Object> refundRowById(long refundId) {
        return jdbcTemplate.queryForMap("SELECT * FROM refunds WHERE id = ?", refundId);
    }

    protected int refundCountForPayment(long paymentId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refunds WHERE payment_id = ?", Integer.class, paymentId);
        return count == null ? 0 : count;
    }

    protected int outboxCount(String dedupKey) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notification_outbox WHERE dedup_key = ?", Integer.class, dedupKey);
        return count == null ? 0 : count;
    }

    protected Map<String, Object> outboxRow(String dedupKey) {
        return jdbcTemplate.queryForMap(
                "SELECT template_code, recipient, subject, payload, status, dedup_key "
                        + "FROM notification_outbox WHERE dedup_key = ?",
                dedupKey);
    }

    protected int auditCount(String action, String targetType, long targetId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_log WHERE action = ? AND target_type = ? AND target_id = ?",
                Integer.class,
                action,
                targetType,
                targetId);
        return count == null ? 0 : count;
    }

    protected Map<String, Object> latestAudit(String action, String targetType, long targetId) {
        return jdbcTemplate.queryForMap(
                "SELECT actor_user_id, action, target_type, target_id, detail FROM security_audit_log "
                        + "WHERE action = ? AND target_type = ? AND target_id = ? ORDER BY id DESC LIMIT 1",
                action,
                targetType,
                targetId);
    }

    protected int historyCount(long orderId, String fromStatus, String toStatus) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_status_history WHERE order_id = ? AND from_status = ? AND to_status = ?",
                Integer.class,
                orderId,
                fromStatus,
                toStatus);
        return count == null ? 0 : count;
    }

    protected int inventoryOnHand(long variantId) {
        Integer onHand = jdbcTemplate.queryForObject(
                "SELECT quantity_on_hand FROM inventory WHERE variant_id = ?", Integer.class, variantId);
        return onHand == null ? 0 : onHand;
    }

    protected int movementTypeCount(long orderId, String type) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inventory_movements WHERE order_id = ? AND type = ?",
                Integer.class,
                orderId,
                type);
        return count == null ? 0 : count;
    }
}
