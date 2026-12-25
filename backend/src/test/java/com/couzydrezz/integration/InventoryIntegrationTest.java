package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

class InventoryIntegrationTest extends AbstractCatalogIntegrationTest {

    private record VariantFixture(long productId, long variantId, String sku) {}

    private VariantFixture createVariantFixture(String token, String label, int initialStock) throws Exception {
        long categoryId = createCategory(token, "Inv " + label + " " + UNIQUE, unique("inv-cat"), null);
        long colorId = createColor(token, "Inv Color " + label + " " + UNIQUE, unique("inv-col"), "#446688");
        long sizeId = createSize(token, unique("IS").toUpperCase(), "Inv Size", 320);
        JsonNode draft = createProduct(token, categoryId, "Inv Product " + label + " " + UNIQUE, unique("inv-prod"), "1000.00", false);
        long productId = draft.get("id").asLong();
        long pc = attachColor(token, productId, colorId);
        String sku = unique("INV-SKU").toUpperCase();
        JsonNode variant = addVariant(token, productId, pc, sizeId, sku, null, initialStock);
        return new VariantFixture(productId, variant.get("variantId").asLong(), sku);
    }

    @Test
    void stock_in_requires_positive_delta_and_adjustment_requires_reason_and_nonzero_delta() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        VariantFixture fixture = createVariantFixture(token, "rules", 0);

        postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "STOCK_IN", "onHandDelta", 0), 400);
        postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "STOCK_IN", "onHandDelta", -2), 400);
        JsonNode stocked = postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "STOCK_IN", "onHandDelta", 5), 200);
        assertThat(stocked.get("quantityOnHand").asInt()).isEqualTo(5);
        assertThat(stocked.get("availableQuantity").asInt()).isEqualTo(5);
        assertThat(stocked.get("lowStockThreshold").asInt()).isEqualTo(5);
        assertThat(stocked.get("lowStock").asBoolean()).isTrue();

        postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "ADJUSTMENT", "onHandDelta", 2, "reason", ""), 400);
        postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "ADJUSTMENT", "onHandDelta", 0, "reason", "fix"), 400);
        postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "ADJUSTMENT", "onHandDelta", 2), 400);
        postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "SALE", "onHandDelta", 2, "reason", "bad type"), 400);
        JsonNode adjusted = postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "ADJUSTMENT", "onHandDelta", -2, "reason", "Damaged"), 200);
        assertThat(adjusted.get("quantityOnHand").asInt()).isEqualTo(3);
        assertThat(adjusted.get("availableQuantity").asInt()).isEqualTo(3);

        JsonNode ledger = getJson(token, "/api/v1/admin/inventory/" + fixture.variantId() + "/movements", 200);
        assertThat(ledger.get("totalItems").asLong()).isEqualTo(2);
        JsonNode newest = ledger.get("items").get(0);
        JsonNode oldest = ledger.get("items").get(1);
        assertThat(newest.get("type").asString()).isEqualTo("ADJUSTMENT");
        assertThat(newest.get("onHandDelta").asInt()).isEqualTo(-2);
        assertThat(newest.get("reservedDelta").asInt()).isZero();
        assertThat(newest.get("reason").asString()).isEqualTo("Damaged");
        assertThat(newest.get("actorUserId").asLong()).isEqualTo(admin.userId());
        assertThat(oldest.get("type").asString()).isEqualTo("STOCK_IN");
        assertThat(oldest.get("onHandDelta").asInt()).isEqualTo(5);
        assertThat(oldest.get("actorUserId").asLong()).isEqualTo(admin.userId());
    }

    @Test
    void adjustment_cannot_fall_below_reserved_and_the_ledger_is_append_only() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        VariantFixture fixture = createVariantFixture(token, "reserved", 5);
        jdbcTemplate.update(
                "UPDATE inventory SET quantity_reserved = 3 WHERE variant_id = ?", fixture.variantId());

        JsonNode below = postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "ADJUSTMENT", "onHandDelta", -3, "reason", "Too much"),
                409);
        assertThat(below.get("code").asString()).isEqualTo("INVENTORY_BELOW_RESERVED");
        Integer onHandAfterFailure = jdbcTemplate.queryForObject(
                "SELECT quantity_on_hand FROM inventory WHERE variant_id = ?", Integer.class, fixture.variantId());
        assertThat(onHandAfterFailure).isEqualTo(5);

        JsonNode atReserved = postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "ADJUSTMENT", "onHandDelta", -2, "reason", "Count correction"),
                200);
        assertThat(atReserved.get("quantityOnHand").asInt()).isEqualTo(3);
        assertThat(atReserved.get("quantityReserved").asInt()).isEqualTo(3);
        assertThat(atReserved.get("availableQuantity").asInt()).isZero();
        assertThat(atReserved.get("lowStock").asBoolean()).isTrue();

        JsonNode restocked = postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "STOCK_IN", "onHandDelta", 4), 200);
        assertThat(restocked.get("quantityOnHand").asInt()).isEqualTo(7);
        assertThat(restocked.get("availableQuantity").asInt()).isEqualTo(4);

        List<Map<String, Object>> rowsBefore = jdbcTemplate.queryForList(
                "SELECT id, variant_id, type, on_hand_delta, reserved_delta, reason, actor_user_id, created_at "
                        + "FROM inventory_movements WHERE variant_id = ? ORDER BY id",
                fixture.variantId());
        assertThat(rowsBefore).hasSize(3);
        List<Long> ids = new ArrayList<>();
        for (Map<String, Object> row : rowsBefore) {
            ids.add(((Number) row.get("id")).longValue());
            assertThat(row.get("variant_id")).isEqualTo(fixture.variantId());
            assertThat(((Number) row.get("reserved_delta")).intValue()).isZero();
        }

        // The ledger exposes no mutation route; DELETE is not mapped and rows stay intact.
        mockMvc.perform(bearer(delete("/api/v1/admin/inventory/" + fixture.variantId() + "/movements"), token))
                .andExpect(status().isMethodNotAllowed());
        jdbcTemplate.update(
                "UPDATE inventory SET quantity_reserved = 0 WHERE variant_id = ?", fixture.variantId());
        postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", fixture.variantId(), "type", "STOCK_IN", "onHandDelta", 1, "reason", "Delivery"), 200);
        List<Map<String, Object>> rowsAfter = jdbcTemplate.queryForList(
                "SELECT id, type, on_hand_delta, reserved_delta, reason, actor_user_id, created_at "
                        + "FROM inventory_movements WHERE variant_id = ? ORDER BY id",
                fixture.variantId());
        assertThat(rowsAfter).hasSize(4);
        assertThat(ids).hasSize(3).doesNotHaveDuplicates();
        for (int index = 0; index < rowsBefore.size(); index++) {
            assertThat(((Number) rowsAfter.get(index).get("id")).longValue()).isEqualTo(ids.get(index));
            Map<String, Object> before = rowsBefore.get(index);
            Map<String, Object> after = rowsAfter.get(index);
            assertThat(after.get("id")).isEqualTo(before.get("id"));
            assertThat(after.get("type")).isEqualTo(before.get("type"));
            assertThat(after.get("on_hand_delta")).isEqualTo(before.get("on_hand_delta"));
            assertThat(after.get("reason")).isEqualTo(before.get("reason"));
            assertThat(after.get("created_at")).isEqualTo(before.get("created_at"));
        }

        JsonNode ledger = getJson(token, "/api/v1/admin/inventory/" + fixture.variantId() + "/movements?page=1&pageSize=2", 200);
        assertThat(ledger.get("items")).hasSize(2);
        assertThat(ledger.get("totalItems").asLong()).isEqualTo(4);
        assertThat(ledger.get("totalPages").asInt()).isEqualTo(2);

        // Movement rows cannot be removed while the variant exists (FK RESTRICT + no API).
        mockMvc.perform(bearer(delete("/api/v1/admin/inventory/" + fixture.variantId() + "/movements/1"), token))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void inventory_listing_filters_by_sku_product_name_and_low_stock() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        String productToken = "LowStock" + UNIQUE;
        long categoryId = createCategory(token, "Listing " + UNIQUE, unique("inv-list-cat"), null);
        long colorId = createColor(token, "Listing " + UNIQUE, unique("inv-list-col"), "#AA5500");
        long sizeId = createSize(token, unique("LS").toUpperCase(), "Listing Size", 330);
        JsonNode draft = createProduct(token, categoryId, productToken + " Jacket", unique("low-stock-jacket"), "4000.00", false);
        long productId = draft.get("id").asLong();
        long pc = attachColor(token, productId, colorId);
        String lowSku = unique("LOW-SKU").toUpperCase();
        JsonNode lowVariant = addVariant(token, productId, pc, sizeId, lowSku, null, 2);
        long lowVariantId = lowVariant.get("variantId").asLong();

        JsonNode bySku = getJson(token, "/api/v1/admin/inventory?q=" + lowSku, 200);
        assertThat(bySku.get("totalItems").asLong()).isEqualTo(1);
        JsonNode row = bySku.get("items").get(0);
        assertThat(row.get("variantId").asLong()).isEqualTo(lowVariantId);
        assertThat(row.get("productId").asLong()).isEqualTo(productId);
        assertThat(row.get("productName").asString()).contains(productToken);
        assertThat(row.get("productSlug").asString()).isEqualTo(draft.get("slug").asString());
        assertThat(row.get("sku").asString()).isEqualTo(lowSku);
        assertThat(row.get("colorName").asString()).contains("Listing");
        assertThat(row.get("sizeLabel").asString()).isEqualTo("Listing Size");
        assertThat(row.get("quantityOnHand").asInt()).isEqualTo(2);
        assertThat(row.get("availableQuantity").asInt()).isEqualTo(2);
        assertThat(row.get("lowStock").asBoolean()).isTrue();

        JsonNode byName = getJson(token, "/api/v1/admin/inventory?q=" + productToken, 200);
        assertThat(byName.get("totalItems").asLong()).isEqualTo(1);
        JsonNode byWildcard = getJson(token, "/api/v1/admin/inventory?q=%25", 200);
        assertThat(byWildcard.get("totalItems").asLong()).isZero();
        JsonNode missing = getJson(token, "/api/v1/admin/inventory?q=zzzz-no-such-sku", 200);
        assertThat(missing.get("totalItems").asLong()).isZero();
        assertThat(missing.get("items")).isEmpty();

        JsonNode lowOnly = getJson(token, "/api/v1/admin/inventory?q=" + productToken + "&lowStock=true", 200);
        assertThat(lowOnly.get("totalItems").asLong()).isEqualTo(1);
        postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", lowVariantId, "type", "STOCK_IN", "onHandDelta", 10), 200);
        JsonNode lowOnlyAfter = getJson(token, "/api/v1/admin/inventory?q=" + productToken + "&lowStock=true", 200);
        assertThat(lowOnlyAfter.get("totalItems").asLong()).isZero();
        JsonNode allAfter = getJson(token, "/api/v1/admin/inventory?q=" + productToken, 200);
        assertThat(allAfter.get("items").get(0).get("lowStock").asBoolean()).isFalse();

        // Zero stock is low stock and has no ledger movement when initial stock was zero.
        JsonNode zeroDraft = createProduct(token, categoryId, "Zero Stock " + UNIQUE, unique("zero-stock"), "100.00", false);
        long zeroId = zeroDraft.get("id").asLong();
        long zeroPc = attachColor(token, zeroId, colorId);
        String zeroSku = unique("ZERO-SKU").toUpperCase();
        JsonNode zeroVariant = addVariant(token, zeroId, zeroPc, sizeId, zeroSku, null, 0);
        long zeroVariantId = zeroVariant.get("variantId").asLong();
        JsonNode zeroRow = getJson(token, "/api/v1/admin/inventory?q=" + zeroSku, 200).get("items").get(0);
        assertThat(zeroRow.get("quantityOnHand").asInt()).isZero();
        assertThat(zeroRow.get("lowStock").asBoolean()).isTrue();
        JsonNode zeroLedger = getJson(token, "/api/v1/admin/inventory/" + zeroVariantId + "/movements", 200);
        assertThat(zeroLedger.get("totalItems").asLong()).isZero();

        getJson(token, "/api/v1/admin/inventory?page=0", 400);
        getJson(token, "/api/v1/admin/inventory?pageSize=101", 400);
        getJson(token, "/api/v1/admin/inventory/999999999/movements", 404);
        postJson(token, "/api/v1/admin/inventory/adjustments",
                body("variantId", 999999999L, "type", "STOCK_IN", "onHandDelta", 1), 404);
    }

    private static Map<String, Object> body(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            map.put((String) pairs[index], pairs[index + 1]);
        }
        return map;
    }
}
