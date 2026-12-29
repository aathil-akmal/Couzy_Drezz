package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.json;
import static com.couzydrezz.support.TestSupport.parse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/** Shared fixtures for Phase 3 cart, checkout, order and payment integration tests. */
abstract class AbstractPhase3IntegrationTest extends AbstractCatalogIntegrationTest {

    protected record VariantFixture(long productId, long variantId, String sku) {}

    protected VariantFixture createVariantFixture(String adminToken, String price, int stock) throws Exception {
        String suffix = unique("p3");
        long categoryId = createCategory(adminToken, "P3 Cat " + suffix, suffix + "-cat", null);
        long colorId = createColor(adminToken, "P3 Color " + suffix, suffix + "-col", "#336699");
        long sizeId = createSize(adminToken, unique("SZ").toUpperCase(), "P3 Size " + suffix, 400);
        PublishedProduct product = createPublishedProduct(
                adminToken,
                categoryId,
                "P3 Product " + suffix,
                suffix + "-prod",
                price,
                false,
                colorId,
                sizeId,
                null,
                stock);
        return new VariantFixture(product.productId(), product.variantId(), "CD-" + UNIQUE + "-" + product.productId());
    }

    protected Map<String, Object> addressPayload(String recipient, String phone, boolean defaultShipping, boolean defaultBilling) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("label", "Home");
        payload.put("recipientName", recipient);
        payload.put("phone", phone);
        payload.put("line1", "12 Temple Road");
        payload.put("line2", null);
        payload.put("province", "Western");
        payload.put("district", "Colombo");
        payload.put("city", "Colombo");
        payload.put("postalCode", "00100");
        payload.put("countryCode", "LK");
        payload.put("isDefaultShipping", defaultShipping);
        payload.put("isDefaultBilling", defaultBilling);
        return payload;
    }

    protected long createAddress(String token, String recipient, String phone) throws Exception {
        JsonNode response = postJson(
                token, "/api/v1/account/addresses", addressPayload(recipient, phone, true, true), 201);
        return response.get("id").asLong();
    }

    protected JsonNode getJson(String token, String path) throws Exception {
        return getJson(token, path, 200);
    }

    protected JsonNode postJson(String token, String path, Map<String, ?> requestBody) throws Exception {
        return postJson(token, path, requestBody, 200);
    }

    protected JsonNode addToCart(String token, long variantId, int quantity) throws Exception {
        return postJson(token, "/api/v1/cart/items", body("variantId", variantId, "quantity", quantity));
    }

    protected MockHttpServletRequestBuilder placeOrderRequest(
            String token, String idempotencyKey, long shippingAddressId, Long billingAddressId, String paymentMethod) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("shippingAddressId", shippingAddressId);
        payload.put("billingAddressId", billingAddressId);
        payload.put("paymentMethod", paymentMethod);
        MockHttpServletRequestBuilder builder = post("/api/v1/account/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(payload));
        if (idempotencyKey != null) {
            builder.header("Idempotency-Key", idempotencyKey);
        }
        return builder;
    }

    protected MvcResult placeOrderRaw(
            String token, String idempotencyKey, Long shippingAddressId, Long billingAddressId, String paymentMethod)
            throws Exception {
        return mockMvc.perform(bearer(placeOrderRequest(
                                token, idempotencyKey, shippingAddressId, billingAddressId, paymentMethod),
                        token))
                .andReturn();
    }

    protected JsonNode placeOrder(
            String token, String idempotencyKey, long shippingAddressId, Long billingAddressId, String paymentMethod)
            throws Exception {
        MvcResult result = mockMvc.perform(bearer(placeOrderRequest(
                                token, idempotencyKey, shippingAddressId, billingAddressId, paymentMethod),
                        token))
                .andExpect(status().isCreated())
                .andReturn();
        return parse(result);
    }

    protected MvcResult postPaymentRetry(String token, String orderNumber, String idempotencyKey) throws Exception {
        MockHttpServletRequestBuilder builder = post("/api/v1/account/orders/" + orderNumber + "/payments");
        if (idempotencyKey != null) {
            builder.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(bearer(builder, token)).andReturn();
    }

    protected MvcResult simulateGateway(String token, String paymentReference, String outcome) throws Exception {
        return mockMvc.perform(bearer(
                        post("/api/v1/fake-gateway/checkout/" + paymentReference + "/simulate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(body("outcome", outcome))),
                        token))
                .andReturn();
    }

    protected JsonNode simulateGatewayOk(String token, String paymentReference, String outcome) throws Exception {
        MvcResult result = mockMvc.perform(bearer(
                        post("/api/v1/fake-gateway/checkout/" + paymentReference + "/simulate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(body("outcome", outcome))),
                        token))
                .andExpect(status().isOk())
                .andReturn();
        return parse(result);
    }

    protected JsonNode getOrder(String token, String orderNumber) throws Exception {
        return getJson(token, "/api/v1/account/orders/" + orderNumber);
    }

    protected void expireHoldInDatabase(String orderNumber) {
        jdbcTemplate.update(
                "UPDATE orders SET stock_reserved_until = DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 5 MINUTE) "
                        + "WHERE order_number = ?",
                orderNumber);
    }

    protected int orderCountForUser(long userId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM orders WHERE user_id = ?", Integer.class, userId);
        return count == null ? 0 : count;
    }

    protected int reservedForVariant(long variantId) {
        Integer reserved = jdbcTemplate.queryForObject(
                "SELECT quantity_reserved FROM inventory WHERE variant_id = ?", Integer.class, variantId);
        return reserved == null ? 0 : reserved;
    }

    protected int movementCount(long orderId, String type) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inventory_movements WHERE order_id = ? AND type = ?",
                Integer.class,
                orderId,
                type);
        return count == null ? 0 : count;
    }

    protected long orderId(String orderNumber) {
        Long id = jdbcTemplate.queryForObject(
                "SELECT id FROM orders WHERE order_number = ?", Long.class, orderNumber);
        return id == null ? 0 : id;
    }

    protected JsonNode postSignedWebhook(String provider, String rawBody) throws Exception {
        return parse(mockMvc.perform(post("/api/v1/webhooks/payments/" + provider)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content(rawBody))
                .andReturn());
    }

    @SuppressWarnings("unused")
    private static TestSupport.CustomerSession unused() {
        return null;
    }
}
