package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.json;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

class AddressAndCartIntegrationTest extends AbstractPhase3IntegrationTest {

    @Test
    void address_crud_defaults_normalise_phone_and_enforce_ownership() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "addr-owner");
        TestSupport.CustomerSession other = registerCustomer(mockMvc, "addr-other");
        String token = customer.accessToken();
        String otherToken = other.accessToken();

        MvcResult createdResult = mockMvc.perform(bearer(
                        post("/api/v1/account/addresses")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(addressPayload("Nimal Perera", "0771234567", true, true))),
                        token))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode first = parse(createdResult);
        long firstId = first.get("id").asLong();
        assertThat(first.get("phone").asString()).isEqualTo("+94771234567");
        assertThat(first.get("countryCode").asString()).isEqualTo("LK");
        assertThat(first.get("district").asString()).isEqualTo("Colombo");
        assertThat(first.get("isDefaultShipping").asBoolean()).isTrue();
        assertThat(first.get("isDefaultBilling").asBoolean()).isTrue();

        JsonNode second = postJson(
                token,
                "/api/v1/account/addresses",
                addressPayload("Nimal Office", "+94712345678", true, false),
                201);
        long secondId = second.get("id").asLong();

        JsonNode list = getJson(token, "/api/v1/account/addresses");
        assertThat(list).hasSize(2);
        assertThat(list.get(0).get("isDefaultShipping").asBoolean()).isFalse();
        assertThat(list.get(0).get("isDefaultBilling").asBoolean()).isTrue();
        assertThat(list.get(1).get("isDefaultShipping").asBoolean()).isTrue();
        assertThat(list.get(1).get("isDefaultBilling").asBoolean()).isFalse();

        JsonNode billingDefault = postJson(
                token, "/api/v1/account/addresses/" + secondId + "/set-default", body("type", "BILLING"));
        assertThat(billingDefault.get("isDefaultBilling").asBoolean()).isTrue();
        assertThat(billingDefault.get("isDefaultShipping").asBoolean()).isTrue();
        list = getJson(token, "/api/v1/account/addresses");
        assertThat(list.get(0).get("isDefaultBilling").asBoolean()).isFalse();

        Map<String, Object> update = addressPayload("Nimal Home", "0712345678", true, true);
        update.put("province", "Central");
        update.put("district", "Kandy");
        update.put("city", "Kandy");
        update.put("postalCode", "20000");
        JsonNode updated = putJson(token, "/api/v1/account/addresses/" + firstId, update, 200);
        assertThat(updated.get("phone").asString()).isEqualTo("+94712345678");
        assertThat(updated.get("province").asString()).isEqualTo("Central");
        assertThat(updated.get("district").asString()).isEqualTo("Kandy");
        assertThat(updated.get("isDefaultShipping").asBoolean()).isTrue();
        assertThat(updated.get("isDefaultBilling").asBoolean()).isTrue();

        // Validation: wrong district for province, bad phone, bad postal code, free-choice country.
        Map<String, Object> badDistrict = addressPayload("A", "0771234567", false, false);
        badDistrict.put("district", "Kandy");
        postJson(token, "/api/v1/account/addresses", badDistrict, 400);
        Map<String, Object> badPhone = addressPayload("A", "0112345678", false, false);
        postJson(token, "/api/v1/account/addresses", badPhone, 400);
        Map<String, Object> badPostal = addressPayload("A", "0771234567", false, false);
        badPostal.put("postalCode", "123");
        postJson(token, "/api/v1/account/addresses", badPostal, 400);
        Map<String, Object> badCountry = addressPayload("A", "0771234567", false, false);
        badCountry.put("countryCode", "US");
        postJson(token, "/api/v1/account/addresses", badCountry, 400);

        // Ownership: foreign caller receives 404 for every address operation.
        mockMvc.perform(bearer(get("/api/v1/account/addresses/" + firstId), otherToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(bearer(put("/api/v1/account/addresses/" + firstId), otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(addressPayload("Hacker", "0771234567", true, true))))
                .andExpect(status().isNotFound());
        mockMvc.perform(bearer(post("/api/v1/account/addresses/" + firstId + "/set-default"), otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body("type", "SHIPPING"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(bearer(delete("/api/v1/account/addresses/" + firstId), otherToken))
                .andExpect(status().isNotFound());

        // Deleting one of two addresses keeps exactly one default of each type.
        mockMvc.perform(bearer(delete("/api/v1/account/addresses/" + firstId), token))
                .andExpect(status().isNoContent());
        JsonNode remaining = getJson(token, "/api/v1/account/addresses");
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).get("id").asLong()).isEqualTo(secondId);
        assertThat(remaining.get(0).get("isDefaultShipping").asBoolean()).isTrue();
        assertThat(remaining.get(0).get("isDefaultBilling").asBoolean()).isTrue();
        mockMvc.perform(bearer(get("/api/v1/account/addresses/" + firstId), token))
                .andExpect(status().isNotFound());
    }

    @Test
    void cart_is_lazy_created_recalculated_and_rejects_beyond_available_stock() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "1250.00", 2);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "cart-owner");
        String token = customer.accessToken();

        JsonNode emptyCart = getJson(token, "/api/v1/cart");
        assertThat(emptyCart.get("items")).isEmpty();
        assertThat(emptyCart.get("subtotal").asString()).isEqualTo("0.00");
        assertThat(emptyCart.get("currency").asString()).isEqualTo("LKR");
        assertThat(emptyCart.get("totalQuantity").asInt()).isZero();
        Integer cartRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM carts WHERE user_id = ?", Integer.class, customer.userId());
        assertThat(cartRows).isEqualTo(1);

        JsonNode added = addToCart(token, fixture.variantId(), 1);
        JsonNode line = added.get("items").get(0);
        assertThat(line.get("variantId").asLong()).isEqualTo(fixture.variantId());
        assertThat(line.get("unitPrice").asString()).isEqualTo("1250.00");
        assertThat(line.get("lineTotal").asString()).isEqualTo("1250.00");
        assertThat(line.get("quantity").asInt()).isEqualTo(1);
        assertThat(line.get("availableQuantity").asInt()).isEqualTo(2);
        assertThat(line.get("availability").asString()).isEqualTo("LOW_STOCK");
        assertThat(added.get("subtotal").asString()).isEqualTo("1250.00");
        assertThat(added.get("totalQuantity").asInt()).isEqualTo(1);

        JsonNode incremented = addToCart(token, fixture.variantId(), 1);
        assertThat(incremented.get("items").get(0).get("quantity").asInt()).isEqualTo(2);
        assertThat(incremented.get("subtotal").asString()).isEqualTo("2500.00");

        MvcResult tooMany = mockMvc.perform(bearer(post("/api/v1/cart/items"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body("variantId", fixture.variantId(), "quantity", 1))))
                .andExpect(status().isConflict())
                .andReturn();
        JsonNode tooManyJson = parse(tooMany);
        assertThat(tooManyJson.get("code").asString()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(tooManyJson.get("detail").asString()).contains("P3 Product").contains("P3 Color");
        assertThat(tooManyJson.get("fieldErrors").get(0).get("field").asString()).isEqualTo("quantity");

        MvcResult patchBeyond = mockMvc.perform(bearer(patch("/api/v1/cart/items/" + fixture.variantId()), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body("quantity", 3))))
                .andExpect(status().isConflict())
                .andReturn();
        assertThat(parse(patchBeyond).get("code").asString()).isEqualTo("INSUFFICIENT_STOCK");

        mockMvc.perform(bearer(patch("/api/v1/cart/items/" + fixture.variantId()), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body("quantity", 0))))
                .andExpect(status().isBadRequest());

        JsonNode patched = parse(mockMvc.perform(bearer(patch("/api/v1/cart/items/" + fixture.variantId()), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body("quantity", 2))))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(patched.get("items").get(0).get("quantity").asInt()).isEqualTo(2);

        // Price changes are reflected on the next read; cart stores no price.
        jdbcTemplate.update("UPDATE products SET base_price = 1500.00 WHERE id = ?", fixture.productId());
        JsonNode repriced = getJson(token, "/api/v1/cart");
        assertThat(repriced.get("items").get(0).get("unitPrice").asString()).isEqualTo("1500.00");
        assertThat(repriced.get("items").get(0).get("lineTotal").asString()).isEqualTo("3000.00");
        assertThat(repriced.get("subtotal").asString()).isEqualTo("3000.00");

        mockMvc.perform(bearer(delete("/api/v1/cart/items/" + fixture.variantId()), token))
                .andExpect(status().isNoContent());
        JsonNode afterRemove = getJson(token, "/api/v1/cart");
        assertThat(afterRemove.get("items")).isEmpty();

        // Deactivating the product makes the line UNAVAILABLE while still visible until explicitly removed.
        addToCart(token, fixture.variantId(), 1);
        jdbcTemplate.update("UPDATE products SET status = 'DRAFT' WHERE id = ?", fixture.productId());
        JsonNode unavailable = getJson(token, "/api/v1/cart");
        assertThat(unavailable.get("items").get(0).get("availability").asString()).isEqualTo("UNAVAILABLE");
        assertThat(unavailable.get("items").get(0).get("availableQuantity").asInt()).isZero();
        mockMvc.perform(bearer(delete("/api/v1/cart"), token)).andExpect(status().isNoContent());
        assertThat(getJson(token, "/api/v1/cart").get("items")).isEmpty();
    }

    @Test
    void checkout_preview_matches_placed_order_totals_and_is_idempotent() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "8900.00", 4);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "checkout-match");
        TestSupport.CustomerSession other = registerCustomer(mockMvc, "checkout-foreign");
        String token = customer.accessToken();
        long shippingId = createAddress(token, "Kasun Perera", "0771234567");
        Map<String, Object> billingPayload = addressPayload("Kasun Billing", "0779999999", false, false);
        billingPayload.put("line1", "45 Galle Road");
        long billingId = postJson(token, "/api/v1/account/addresses", billingPayload, 201).get("id").asLong();
        long foreignAddressId = createAddress(other.accessToken(), "Other Person", "0771111111");

        // Empty cart preview fails cleanly.
        MvcResult emptyPreview = mockMvc.perform(bearer(post("/api/v1/checkout/preview"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body("shippingAddressId", shippingId))))
                .andExpect(status().isConflict())
                .andReturn();
        assertThat(parse(emptyPreview).get("code").asString()).isEqualTo("CART_EMPTY");

        addToCart(token, fixture.variantId(), 2);

        MvcResult foreignPreview = mockMvc.perform(bearer(post("/api/v1/checkout/preview"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body("shippingAddressId", foreignAddressId))))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(parse(foreignPreview).get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");
        mockMvc.perform(bearer(post("/api/v1/checkout/preview"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body("shippingAddressId", 99999999L))))
                .andExpect(status().isNotFound());

        JsonNode preview = postJson(
                token, "/api/v1/checkout/preview", body("shippingAddressId", shippingId, "billingAddressId", billingId));
        assertThat(preview.get("items")).hasSize(1);
        JsonNode previewItem = preview.get("items").get(0);
        assertThat(previewItem.get("unitPrice").asString()).isEqualTo("8900.00");
        assertThat(previewItem.get("lineTotal").asString()).isEqualTo("17800.00");
        assertThat(previewItem.get("quantity").asInt()).isEqualTo(2);
        assertThat(previewItem.get("availability").asString()).isEqualTo("LOW_STOCK");
        assertThat(preview.get("subtotal").asString()).isEqualTo("17800.00");
        assertThat(preview.get("shippingFee").asString()).isEqualTo("350.00");
        assertThat(preview.get("taxTotal").asString()).isEqualTo("0.00");
        assertThat(preview.get("discountTotal").asString()).isEqualTo("0.00");
        assertThat(preview.get("grandTotal").asString()).isEqualTo("18150.00");
        assertThat(preview.get("currency").asString()).isEqualTo("LKR");
        assertThat(preview.get("warnings")).isNotNull();

        // Missing Idempotency-Key is a validation error and creates nothing.
        MvcResult missingKey = placeOrderRaw(token, null, shippingId, billingId, "COD");
        assertThat(missingKey.getResponse().getStatus()).isEqualTo(400);
        assertThat(parse(missingKey).get("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(orderCountForUser(customer.userId())).isZero();

        String key = "place-key-1";
        JsonNode order = placeOrder(token, key, shippingId, billingId, "COD");
        String orderNumber = order.get("orderNumber").asString();
        assertThat(orderNumber).matches("CD-\\d{8}-[A-Z2-9]{8}");
        assertThat(order.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(order.get("paymentMethod").asString()).isEqualTo("COD");
        assertThat(order.get("subtotal").asString()).isEqualTo(preview.get("subtotal").asString());
        assertThat(order.get("shippingFee").asString()).isEqualTo(preview.get("shippingFee").asString());
        assertThat(order.get("taxTotal").asString()).isEqualTo(preview.get("taxTotal").asString());
        assertThat(order.get("discountTotal").asString()).isEqualTo(preview.get("discountTotal").asString());
        assertThat(order.get("grandTotal").asString()).isEqualTo(preview.get("grandTotal").asString());
        assertThat(order.get("currency").asString()).isEqualTo("LKR");
        assertThat(order.get("stockReservedUntil").isNull()).isTrue();
        assertThat(order.get("confirmedAt").isNull()).isFalse();
        assertThat(order.get("shippingAddress").get("recipientName").asString()).isEqualTo("Kasun Perera");
        assertThat(order.get("shippingAddress").get("phone").asString()).isEqualTo("+94771234567");
        assertThat(order.get("billingAddress").get("recipientName").asString()).isEqualTo("Kasun Billing");
        assertThat(order.get("items").get(0).get("quantity").asInt()).isEqualTo(2);
        assertThat(order.get("items").get(0).get("lineTotal").asString()).isEqualTo("17800.00");
        assertThat(order.get("items").get(0).get("reviewEligible").asBoolean()).isFalse();
        assertThat(order.get("statusHistory")).hasSize(1);
        assertThat(order.get("statusHistory").get(0).get("fromStatus").isNull()).isTrue();
        assertThat(order.get("statusHistory").get(0).get("toStatus").asString()).isEqualTo("PROCESSING");
        assertThat(order.get("payment").get("provider").asString()).isEqualTo("COD");
        assertThat(order.get("payment").get("status").asString()).isEqualTo("PENDING");
        assertThat(order.get("payment").get("amount").asString()).isEqualTo("18150.00");

        // Cart cleared and stock reserved atomically.
        assertThat(getJson(token, "/api/v1/cart").get("items")).isEmpty();
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);
        long orderId = orderId(orderNumber);
        assertThat(movementCount(orderId, "RESERVATION")).isEqualTo(1);

        // Exact replay returns the original order without duplicating anything.
        JsonNode replay = placeOrder(token, key, shippingId, billingId, "COD");
        assertThat(replay.get("orderNumber").asString()).isEqualTo(orderNumber);
        assertThat(orderCountForUser(customer.userId())).isEqualTo(1);
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(2);
        assertThat(movementCount(orderId, "RESERVATION")).isEqualTo(1);
        Integer paymentCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE order_id = ?", Integer.class, orderId);
        assertThat(paymentCount).isEqualTo(1);

        // Same key with a different payload is refused and changes nothing.
        MvcResult reused = placeOrderRaw(token, key, shippingId, billingId, "ONLINE");
        assertThat(reused.getResponse().getStatus()).isEqualTo(409);
        assertThat(parse(reused).get("code").asString()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(orderCountForUser(customer.userId())).isEqualTo(1);

        // Separate billing address creates a second snapshot; default billing=shipping keeps only SHIPPING.
        addToCart(token, fixture.variantId(), 1);
        JsonNode secondOrder = placeOrder(token, "place-key-2", shippingId, null, "COD");
        assertThat(secondOrder.get("billingAddress").isNull()).isTrue();
        assertThat(secondOrder.get("orderNumber").asString()).isNotEqualTo(orderNumber);
        Integer billingSnapshots = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_addresses WHERE order_id = ? AND type = 'BILLING'",
                Integer.class,
                orderId(secondOrder.get("orderNumber").asString()));
        assertThat(billingSnapshots).isZero();
    }

    @Test
    void low_stock_line_at_threshold_previews_without_blocking_warnings_and_places_order() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        VariantFixture fixture = createVariantFixture(admin.accessToken(), "4500.00", 5);
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "low-stock-checkout");
        String token = customer.accessToken();
        long shippingId = createAddress(token, "Low Stock Buyer", "0771234567");

        Integer threshold = jdbcTemplate.queryForObject(
                "SELECT low_stock_threshold FROM inventory WHERE variant_id = ?",
                Integer.class,
                fixture.variantId());
        assertThat(threshold).isEqualTo(5);

        // Exactly at the low-stock threshold: quantity 1 with 5 units available and threshold 5.
        JsonNode cart = addToCart(token, fixture.variantId(), 1);
        JsonNode cartLine = cart.get("items").get(0);
        assertThat(cartLine.get("quantity").asInt()).isEqualTo(1);
        assertThat(cartLine.get("availableQuantity").asInt()).isEqualTo(5);
        assertThat(cartLine.get("availability").asString()).isEqualTo("LOW_STOCK");

        JsonNode preview = postJson(
                token, "/api/v1/checkout/preview", body("shippingAddressId", shippingId));
        JsonNode previewItem = preview.get("items").get(0);
        assertThat(previewItem.get("quantity").asInt()).isEqualTo(1);
        assertThat(previewItem.get("availableQuantity").asInt()).isEqualTo(5);
        assertThat(previewItem.get("availability").asString()).isEqualTo("LOW_STOCK");
        assertThat(preview.get("warnings")).isEmpty();
        assertThat(preview.get("subtotal").asString()).isEqualTo("4500.00");
        assertThat(preview.get("grandTotal").asString()).isEqualTo("4850.00");

        // Low stock is informational only; checkout and order placement still succeed.
        JsonNode order = placeOrder(token, "low-stock-key", shippingId, null, "COD");
        assertThat(order.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(order.get("items")).hasSize(1);
        assertThat(order.get("items").get(0).get("quantity").asInt()).isEqualTo(1);
        assertThat(order.get("grandTotal").asString()).isEqualTo("4850.00");
        assertThat(reservedForVariant(fixture.variantId())).isEqualTo(1);
        assertThat(orderCountForUser(customer.userId())).isEqualTo(1);
        assertThat(getJson(token, "/api/v1/cart").get("items")).isEmpty();
    }

    @Test
    void empty_cart_and_insufficient_stock_leave_no_order_payment_or_partial_reservation() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String adminToken = admin.accessToken();
        VariantFixture firstVariant = createVariantFixture(adminToken, "1000.00", 5);
        VariantFixture lastUnitVariant = createVariantFixture(adminToken, "2000.00", 1);

        TestSupport.CustomerSession buyer = registerCustomer(mockMvc, "atomic-buyer");
        TestSupport.CustomerSession rival = registerCustomer(mockMvc, "atomic-rival");
        long buyerAddress = createAddress(buyer.accessToken(), "Buyer", "0771234567");
        long rivalAddress = createAddress(rival.accessToken(), "Rival", "0777654321");

        // Empty cart: 409 CART_EMPTY and nothing written.
        MvcResult empty = placeOrderRaw(buyer.accessToken(), "empty-key", buyerAddress, null, "COD");
        assertThat(empty.getResponse().getStatus()).isEqualTo(409);
        assertThat(parse(empty).get("code").asString()).isEqualTo("CART_EMPTY");
        assertThat(orderCountForUser(buyer.userId())).isZero();
        Integer buyerPayments = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payments p JOIN orders o ON o.id = p.order_id WHERE o.user_id = ?",
                Integer.class,
                buyer.userId());
        assertThat(buyerPayments).isZero();

        // Buyer adds a healthy line and the last unit of the second variant while both are available.
        addToCart(buyer.accessToken(), firstVariant.variantId(), 2);
        addToCart(buyer.accessToken(), lastUnitVariant.variantId(), 1);

        // Rival takes the last unit of the second variant before buyer checks out.
        addToCart(rival.accessToken(), lastUnitVariant.variantId(), 1);
        JsonNode rivalOrder = placeOrder(rival.accessToken(), "rival-key", rivalAddress, null, "COD");
        assertThat(rivalOrder.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(reservedForVariant(lastUnitVariant.variantId())).isEqualTo(1);

        // Buyer's cart now shows the out-of-stock line; placement fails naming the line.
        JsonNode cart = getJson(buyer.accessToken(), "/api/v1/cart");
        assertThat(cart.get("items")).hasSize(2);
        JsonNode badLine = cart.get("items").get(1);
        assertThat(badLine.get("variantId").asLong()).isEqualTo(lastUnitVariant.variantId());
        assertThat(badLine.get("availability").asString()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(badLine.get("availableQuantity").asInt()).isZero();

        JsonNode preview = postJson(
                buyer.accessToken(), "/api/v1/checkout/preview", body("shippingAddressId", buyerAddress));
        assertThat(preview.get("warnings").toString()).contains("Only 0 units of");
        assertThat(preview.get("items").get(1).get("availability").asString()).isEqualTo("INSUFFICIENT_STOCK");

        Integer movementsBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inventory_movements", Integer.class);
        MvcResult rejected = placeOrderRaw(
                buyer.accessToken(), "insufficient-key", buyerAddress, null, "COD");
        assertThat(rejected.getResponse().getStatus()).isEqualTo(409);
        JsonNode rejectedJson = parse(rejected);
        assertThat(rejectedJson.get("code").asString()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(rejectedJson.get("detail").asString()).contains("P3 Product").contains("P3 Color");
        assertThat(rejectedJson.get("fieldErrors").get(0).get("field").asString()).isEqualTo("quantity");

        // Whole transaction rolled back: no order, no payment, healthy line not reserved, cart untouched.
        assertThat(orderCountForUser(buyer.userId())).isZero();
        Integer buyerPaymentsAfter = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payments p JOIN orders o ON o.id = p.order_id WHERE o.user_id = ?",
                Integer.class,
                buyer.userId());
        assertThat(buyerPaymentsAfter).isZero();
        assertThat(reservedForVariant(firstVariant.variantId())).isZero();
        assertThat(reservedForVariant(lastUnitVariant.variantId())).isEqualTo(1);
        Integer movementsAfter = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inventory_movements", Integer.class);
        assertThat(movementsAfter).isEqualTo(movementsBefore);
        assertThat(getJson(buyer.accessToken(), "/api/v1/cart").get("items")).hasSize(2);

        // Removing the unavailable line makes checkout succeed for the remaining line.
        mockMvc.perform(bearer(delete("/api/v1/cart/items/" + lastUnitVariant.variantId()), buyer.accessToken()))
                .andExpect(status().isNoContent());
        JsonNode placed = placeOrder(buyer.accessToken(), "insufficient-key", buyerAddress, null, "COD");
        assertThat(placed.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(reservedForVariant(firstVariant.variantId())).isEqualTo(2);
        assertThat(placed.get("items")).hasSize(1);
    }
}
