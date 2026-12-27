package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

class CatalogIntegrationTest extends AbstractCatalogIntegrationTest {

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void public_catalog_exposes_only_active_products_and_hides_drafts_archived_and_inactive_categories()
            throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        String rootSlug = unique("root");
        long rootId = createCategory(token, "Root " + UNIQUE, rootSlug, null);
        String childSlug = unique("child");
        long childId = createCategory(token, "Child " + UNIQUE, childSlug, rootId);
        long colorId = createColor(token, "Test Blush", unique("blush"), "#F4C7C3");
        long sizeId = createSize(token, unique("SZ").toUpperCase(), "Test Size", 200);

        PublishedProduct active = createPublishedProduct(
                token, childId, "Aria Linen Dress " + UNIQUE, unique("aria"), "8900.00", true,
                colorId, sizeId, null, 4);
        JsonNode draft = createProduct(token, childId, "Draft Dress " + UNIQUE, unique("draft"), "5000.00", false);
        PublishedProduct archivedBase = createPublishedProduct(
                token, childId, "Archived Dress " + UNIQUE, unique("archived"), "7000.00", false,
                colorId, sizeId, null, 2);
        JsonNode archived = putJson(
                token,
                "/api/v1/admin/products/" + archivedBase.productId(),
                publishBody(archivedBase.detail(), "ARCHIVED"),
                200);

        String tree = getJson(null, "/api/v1/categories", 200).toString();
        assertThat(tree).contains(rootSlug).contains(childSlug);

        JsonNode category = getJson(null, "/api/v1/categories/" + childSlug, 200);
        assertThat(category.get("name").asString()).isEqualTo("Child " + UNIQUE);
        assertThat(category.get("breadcrumb")).hasSize(2);
        assertThat(category.get("breadcrumb").get(0).get("slug").asString()).isEqualTo(rootSlug);
        assertThat(category.get("breadcrumb").get(1).get("slug").asString()).isEqualTo(childSlug);

        JsonNode list = getJson(null, "/api/v1/products?category=" + rootSlug + "&pageSize=100", 200);
        List<String> slugs = new ArrayList<>();
        for (JsonNode item : list.get("items")) {
            slugs.add(item.get("slug").asString());
        }
        assertThat(slugs).contains(active.slug());
        assertThat(slugs).doesNotContain(draft.get("slug").asString());
        assertThat(slugs).doesNotContain(archived.get("slug").asString());

        JsonNode detail = getJson(null, "/api/v1/products/" + active.slug(), 200);
        assertThat(detail.get("basePrice").asString()).isEqualTo("8900.00");
        assertThat(detail.get("colors")).hasSize(1);
        assertThat(detail.get("colors").get(0).get("sizes")).hasSize(1);
        assertThat(detail.get("colors").get(0).get("sizes").get(0).get("price").asString()).isEqualTo("8900.00");
        assertThat(detail.get("colors").get(0).get("sizes").get(0).get("inStock").asBoolean()).isTrue();

        JsonNode draftPublic = getJson(null, "/api/v1/products/" + draft.get("slug").asString(), 404);
        assertThat(draftPublic.get("code").asString()).isEqualTo("PRODUCT_NOT_FOUND");
        JsonNode archivedPublic = getJson(null, "/api/v1/products/" + archived.get("slug").asString(), 404);
        assertThat(archivedPublic.get("code").asString()).isEqualTo("PRODUCT_NOT_FOUND");

        // Deactivating the parent category hides its whole subtree from public reads.
        long inactiveCategoryId = createCategory(token, "Hidden " + UNIQUE, unique("hidden-root"), null);
        String hiddenSlug = unique("hidden-parent");
        long hiddenParentId = createCategory(token, "Hidden Parent " + UNIQUE, hiddenSlug, inactiveCategoryId);
        PublishedProduct hiddenProduct = createPublishedProduct(
                token, hiddenParentId, "Hidden Dress " + UNIQUE, unique("hidden-product"), "3000.00", false,
                colorId, sizeId, null, 1);
        Map<String, Object> deactivate = new LinkedHashMap<>();
        deactivate.put("name", "Hidden Parent " + UNIQUE);
        deactivate.put("slug", hiddenSlug);
        deactivate.put("description", "Desc");
        deactivate.put("parentId", inactiveCategoryId);
        deactivate.put("displayOrder", 10);
        deactivate.put("isActive", false);
        putJson(token, "/api/v1/admin/categories/" + hiddenParentId, deactivate, 200);

        JsonNode hiddenDetail = getJson(null, "/api/v1/products/" + hiddenProduct.slug(), 404);
        assertThat(hiddenDetail.get("code").asString()).isEqualTo("PRODUCT_NOT_FOUND");
        JsonNode hiddenCategory = getJson(null, "/api/v1/categories/" + hiddenSlug, 404);
        assertThat(hiddenCategory.get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");
        JsonNode hiddenList = getJson(null, "/api/v1/products?category=" + hiddenSlug, 404);
        assertThat(hiddenList.get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");
        JsonNode publicTree = getJson(null, "/api/v1/categories", 200);
        assertThat(publicTree.toString()).doesNotContain(hiddenSlug);
    }

    @Test
    void parent_category_filter_includes_descendants_and_colour_size_price_and_sort_filters_work()
            throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        String rootSlug = unique("filter-root");
        long rootId = createCategory(token, "Filter Root " + UNIQUE, rootSlug, null);
        String childSlug = unique("filter-child");
        long childId = createCategory(token, "Filter Child " + UNIQUE, childSlug, rootId);
        String grandchildSlug = unique("filter-grandchild");
        long grandchildId = createCategory(token, "Filter Grandchild " + UNIQUE, grandchildSlug, childId);
        long colorA = createColor(token, "Coral " + UNIQUE, unique("coral"), "#FF7F50");
        long colorB = createColor(token, "Teal " + UNIQUE, unique("teal"), "#008080");
        long sizeA = createSize(token, unique("SA").toUpperCase(), "Size A", 210);
        long sizeB = createSize(token, unique("SB").toUpperCase(), "Size B", 220);

        PublishedProduct p1 = createPublishedProduct(
                token, rootId, "Alpha " + UNIQUE, unique("alpha"), "500.00", false,
                colorA, sizeA, null, 1);
        Thread.sleep(5);
        PublishedProduct p2 = createPublishedProduct(
                token, childId, "Beta " + UNIQUE, unique("beta"), "1000.00", true,
                colorB, sizeB, "1200.00", 1);
        Thread.sleep(5);
        PublishedProduct p3 = createPublishedProduct(
                token, grandchildId, "Gamma " + UNIQUE, unique("gamma"), "2000.00", false,
                colorA, sizeB, null, 1);

        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&pageSize=100"))
                .containsExactlyInAnyOrder(p1.slug(), p2.slug(), p3.slug());
        assertThat(slugsOf("/api/v1/products?category=" + childSlug + "&pageSize=100"))
                .containsExactlyInAnyOrder(p2.slug(), p3.slug());
        assertThat(slugsOf("/api/v1/products?category=" + grandchildSlug + "&pageSize=100"))
                .containsExactlyInAnyOrder(p3.slug());

        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&color=" + colorSlug(colorA)))
                .containsExactlyInAnyOrder(p1.slug(), p3.slug());
        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&color=" + colorSlug(colorB)))
                .containsExactlyInAnyOrder(p2.slug());
        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&size=" + sizeCode(sizeA)))
                .containsExactlyInAnyOrder(p1.slug());
        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&size=" + sizeCode(sizeB)))
                .containsExactlyInAnyOrder(p2.slug(), p3.slug());

        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&minPrice=600&maxPrice=1500"))
                .containsExactlyInAnyOrder(p2.slug());
        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&minPrice=900"))
                .containsExactlyInAnyOrder(p2.slug(), p3.slug());
        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&maxPrice=1000"))
                .containsExactlyInAnyOrder(p1.slug());

        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&sort=price_asc"))
                .containsExactly(p1.slug(), p2.slug(), p3.slug());
        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&sort=price_desc"))
                .containsExactly(p3.slug(), p2.slug(), p1.slug());
        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&sort=featured"))
                .containsExactly(p2.slug(), p3.slug(), p1.slug());
        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&sort=rating"))
                .containsExactly(p3.slug(), p2.slug(), p1.slug());
        assertThat(slugsOf("/api/v1/products?category=" + rootSlug + "&sort=newest"))
                .containsExactly(p3.slug(), p2.slug(), p1.slug());
    }

    @Test
    void pagination_bounds_card_fields_effective_prices_and_low_stock_are_returned() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        long categoryId = createCategory(token, "Paging " + UNIQUE, unique("paging-root"), null);
        long colorA = createColor(token, "Butter " + UNIQUE, unique("butter"), "#F3E2A9");
        long colorB = createColor(token, "Lilac " + UNIQUE, unique("lilac"), "#D6C6EC");
        long sizeA = createSize(token, unique("PA").toUpperCase(), "Paging A", 230);
        long sizeB = createSize(token, unique("PB").toUpperCase(), "Paging B", 240);
        JsonNode detail = createProduct(token, categoryId, "Paged Tee " + UNIQUE, unique("paged"), "1000.00", false);
        long productId = detail.get("id").asLong();
        long pcA = attachColor(token, productId, colorA);
        long pcB = attachColor(token, productId, colorB);
        addVariant(token, productId, pcA, sizeA, unique("SKU").toUpperCase(), "1500.00", 3);
        addVariant(token, productId, pcA, sizeB, unique("SKU").toUpperCase(), null, 0);
        addVariant(token, productId, pcB, sizeA, unique("SKU").toUpperCase(), "900.00", 20);
        JsonNode firstImage = uploadImage(
                token, productId, pngBytes(), "first.png", "image/png", pcA);
        upload(token, productId, jpegWithExif("HOVER"), "second.jpg", "image/jpeg", "Second photo", pcB, false, 201);
        JsonNode published = publishProduct(token, detail);
        String slug = published.get("slug").asString();

        String categorySlug = jdbcTemplate.queryForObject(
                "SELECT slug FROM categories WHERE id = ?", String.class, categoryId);
        MvcResult listResult = mockMvc.perform(get("/api/v1/products?category=" + categorySlug + "&pageSize=100"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode list = parse(listResult);
        assertThat(list.get("totalItems").asLong()).isEqualTo(1);
        JsonNode card = list.get("items").get(0);
        assertThat(card.get("slug").asString()).isEqualTo(slug);
        assertThat(card.get("basePrice").asString()).isEqualTo("1000.00");
        assertThat(card.get("priceFrom").asString()).isEqualTo("900.00");
        assertThat(card.get("currency").asString()).isEqualTo("LKR");
        assertThat(card.get("inStock").asBoolean()).isTrue();
        assertThat(card.get("colors")).hasSize(2);
        assertThat(card.get("primaryImage").asString()).isEqualTo(firstImage.get("url").asString());
        assertThat(card.get("hoverImage").asString()).contains("/api/v1/media/products/" + productId + "/");
        assertThat(card.get("isFeatured").asBoolean()).isFalse();

        JsonNode publicDetail = getJson(null, "/api/v1/products/" + slug, 200);
        JsonNode colors = publicDetail.get("colors");
        assertThat(colors).hasSize(2);
        List<String> prices = new ArrayList<>();
        boolean lowStockSeen = false;
        boolean outOfStockSeen = false;
        for (JsonNode color : colors) {
            for (JsonNode size : color.get("sizes")) {
                prices.add(size.get("price").asString());
                assertThat(size.get("lowStockThreshold").asInt()).isEqualTo(5);
                if (size.get("availableQuantity").asInt() == 3) {
                    assertThat(size.get("inStock").asBoolean()).isTrue();
                    assertThat(size.get("lowStock").asBoolean()).isTrue();
                    lowStockSeen = true;
                }
                if (size.get("availableQuantity").asInt() == 0) {
                    assertThat(size.get("inStock").asBoolean()).isFalse();
                    outOfStockSeen = true;
                }
            }
        }
        assertThat(prices).containsExactlyInAnyOrder("1500.00", "1000.00", "900.00");
        assertThat(lowStockSeen).isTrue();
        assertThat(outOfStockSeen).isTrue();

        String base = "/api/v1/products?category=" + categorySlug;
        assertThat(getJson(null, base + "&page=0", 400).get("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(getJson(null, base + "&pageSize=0", 400).get("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(getJson(null, base + "&pageSize=101", 400).get("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(getJson(null, base + "&pageSize=100", 200).get("totalItems").asLong()).isEqualTo(1);
        assertThat(getJson(null, base + "&sort=bogus", 400).get("code").asString()).isEqualTo("VALIDATION_FAILED");
        assertThat(getJson(null, base + "&minPrice=-1", 400).get("code").asString()).isEqualTo("VALIDATION_FAILED");
        JsonNode secondPage = getJson(null, base + "&page=2&pageSize=1", 200);
        assertThat(secondPage.get("items")).isEmpty();
        assertThat(secondPage.get("totalItems").asLong()).isEqualTo(1);
        assertThat(secondPage.get("totalPages").asInt()).isEqualTo(1);
        assertThat(secondPage.get("page").asInt()).isEqualTo(2);
    }

    @Test
    void publish_requires_active_variant_and_primary_image_and_stale_versions_conflict() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        long categoryId = createCategory(token, "Publish " + UNIQUE, unique("publish-root"), null);
        long colorId = createColor(token, "Sage " + UNIQUE, unique("sage"), "#B7C9AE");
        long sizeId = createSize(token, unique("PS").toUpperCase(), "Publish Size", 250);
        JsonNode draft = createProduct(token, categoryId, "Publish Me " + UNIQUE, unique("publish-me"), "1200.00", false);
        long productId = draft.get("id").asLong();

        assertThat(putJson(token, "/api/v1/admin/products/" + productId, publishBody(draft, "ACTIVE"), 409)
                        .get("code").asString())
                .isEqualTo("PRODUCT_NOT_PUBLISHABLE");

        long pc = attachColor(token, productId, colorId);
        JsonNode variant = addVariant(token, productId, pc, sizeId, unique("PUB-SKU").toUpperCase(), null, 0);
        assertThat(putJson(token, "/api/v1/admin/products/" + productId, publishBody(draft, "ACTIVE"), 409)
                        .get("code").asString())
                .isEqualTo("PRODUCT_NOT_PUBLISHABLE");

        uploadImage(token, productId, pngBytes(), "primary.png", "image/png", pc);
        JsonNode published = publishProduct(token, draft);
        assertThat(published.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(published.get("version").asInt()).isEqualTo(1);

        assertThat(putJson(token, "/api/v1/admin/products/" + productId, publishBody(draft, "ACTIVE"), 409)
                        .get("code").asString())
                .isEqualTo("STALE_RESOURCE");
        Map<String, Object> renamed = publishBody(published, "ACTIVE");
        renamed.put("name", "Renamed " + UNIQUE);
        JsonNode updated = putJson(token, "/api/v1/admin/products/" + productId, renamed, 200);
        assertThat(updated.get("version").asInt()).isEqualTo(2);
        assertThat(updated.get("name").asString()).isEqualTo("Renamed " + UNIQUE);

        // A variant that is deactivated no longer satisfies the publish gate.
        JsonNode secondDraft = createProduct(token, categoryId, "Second " + UNIQUE, unique("second"), "1300.00", false);
        long secondId = secondDraft.get("id").asLong();
        long secondPc = attachColor(token, secondId, colorId);
        JsonNode secondVariant = addVariant(
                token, secondId, secondPc, sizeId, unique("PUB2-SKU").toUpperCase(), null, 0);
        uploadImage(token, secondId, pngBytes(), "primary.png", "image/png", secondPc);
        Map<String, Object> deactivateVariant = new LinkedHashMap<>();
        deactivateVariant.put("priceOverride", null);
        deactivateVariant.put("isActive", false);
        deactivateVariant.put("version", secondVariant.get("version").asInt());
        putJson(token, "/api/v1/admin/products/" + secondId + "/variants/" + secondVariant.get("variantId").asLong(),
                deactivateVariant, 200);
        assertThat(putJson(token, "/api/v1/admin/products/" + secondId, publishBody(secondDraft, "ACTIVE"), 409)
                        .get("code").asString())
                .isEqualTo("PRODUCT_NOT_PUBLISHABLE");
        assertThat(variant.get("variantId").asLong()).isPositive();
    }

    @Test
    void uniqueness_cycles_primary_image_rules_and_delete_guards_are_enforced() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        String colorSlug = unique("guard-color");
        long colorId = createColor(token, "Guard Colour " + UNIQUE, colorSlug, "#ABCDEF");
        String sizeCode = unique("GS").toUpperCase();
        long sizeId = createSize(token, sizeCode, "Guard Size", 260);
        String categorySlug = unique("guard-root");
        long rootId = createCategory(token, "Guard Root " + UNIQUE, categorySlug, null);
        String childSlug = unique("guard-child");
        long childId = createCategory(token, "Guard Child " + UNIQUE, childSlug, rootId);
        String grandchildSlug = unique("guard-grandchild");
        long grandchildId = createCategory(token, "Guard Grandchild " + UNIQUE, grandchildSlug, childId);

        assertThat(postJson(token, "/api/v1/admin/categories",
                        body("name", "Dup", "slug", categorySlug), 409).get("code").asString())
                .isEqualTo("SLUG_TAKEN");
        assertThat(postJson(token, "/api/v1/admin/colors",
                        body("name", "Dup", "slug", colorSlug, "hexCode", "#112233"), 409).get("code").asString())
                .isEqualTo("SLUG_TAKEN");
        assertThat(postJson(token, "/api/v1/admin/sizes",
                        body("code", sizeCode, "label", "Dup"), 409).get("code").asString())
                .isEqualTo("SIZE_CODE_TAKEN");

        Map<String, Object> cycle = new LinkedHashMap<>();
        cycle.put("name", "Guard Root " + UNIQUE);
        cycle.put("slug", categorySlug);
        cycle.put("description", "Desc");
        cycle.put("parentId", grandchildId);
        cycle.put("displayOrder", 10);
        cycle.put("isActive", true);
        assertThat(putJson(token, "/api/v1/admin/categories/" + rootId, cycle, 409).get("code").asString())
                .isEqualTo("CATEGORY_CYCLE");
        cycle.put("parentId", rootId);
        assertThat(putJson(token, "/api/v1/admin/categories/" + rootId, cycle, 409).get("code").asString())
                .isEqualTo("CATEGORY_CYCLE");

        // Category delete guards.
        assertThat(performJson("DELETE", "/api/v1/admin/categories/" + rootId, token, null, 409)
                        .getResponse().getContentAsString())
                .contains("RESOURCE_IN_USE");
        deleteExpect(token, "/api/v1/admin/categories/" + grandchildId, 204);
        deleteExpect(token, "/api/v1/admin/categories/" + childId, 204);

        // Colour and size delete guards.
        long unreferencedColor = createColor(token, "Unused " + UNIQUE, unique("unused-color"), "#101010");
        long unreferencedSize = createSize(token, unique("US").toUpperCase(), "Unused Size", 270);
        deleteExpect(token, "/api/v1/admin/colors/" + unreferencedColor, 204);
        deleteExpect(token, "/api/v1/admin/sizes/" + unreferencedSize, 204);

        String productSlug = unique("guard-product");
        JsonNode draft = createProduct(token, rootId, "Guard Product " + UNIQUE, productSlug, "1000.00", false);
        long productId = draft.get("id").asLong();
        assertThat(postJson(token, "/api/v1/admin/products",
                        body(
                                "name", "Dup",
                                "slug", productSlug,
                                "categoryId", rootId,
                                "description", "Dup",
                                "basePrice", 10,
                                "currency", "LKR"), 409).get("code").asString())
                .isEqualTo("SLUG_TAKEN");
        // Category with a product cannot be deleted.
        assertThat(performJson("DELETE", "/api/v1/admin/categories/" + rootId, token, null, 409)
                        .getResponse().getStatus()).isEqualTo(409);

        long pc = attachColor(token, productId, colorId);
        String sku = unique("GUARD-SKU").toUpperCase();
        JsonNode variant = addVariant(token, productId, pc, sizeId, sku, null, 3);
        long variantId = variant.get("variantId").asLong();

        // Skinny duplicate on another product uses the same SKU.
        JsonNode other = createProduct(token, rootId, "Other " + UNIQUE, unique("guard-other"), "2000.00", false);
        long otherId = other.get("id").asLong();
        long otherPc = attachColor(token, otherId, colorId);
        assertThat(postJson(token, "/api/v1/admin/products/" + otherId + "/variants",
                        body("productColorId", otherPc, "sizeId", sizeId, "sku", sku), 409).get("code").asString())
                .isEqualTo("SKU_TAKEN");

        // Referenced colour and size cannot be deleted.
        assertThat(performJson("DELETE", "/api/v1/admin/colors/" + colorId, token, null, 409)
                        .getResponse().getContentAsString()).contains("RESOURCE_IN_USE");
        assertThat(performJson("DELETE", "/api/v1/admin/sizes/" + sizeId, token, null, 409)
                        .getResponse().getContentAsString()).contains("RESOURCE_IN_USE");

        // Images: first auto primary, uploading a new primary clears the old, clearing the only primary is rejected.
        JsonNode firstImage = uploadImage(token, productId, pngBytes(), "a.png", "image/png", pc);
        assertThat(firstImage.get("isPrimary").asBoolean()).isTrue();
        JsonNode secondImage = uploadImage(token, productId, pngBytes(), "b.png", "image/png", pc);
        assertThat(secondImage.get("isPrimary").asBoolean()).isFalse();
        MvcResult secondPrimacy = upload(
                token, productId, pngBytes(), "c.png", "image/png", "Third photo", pc, true, 201);
        JsonNode thirdImage = parse(secondPrimacy);
        assertThat(thirdImage.get("isPrimary").asBoolean()).isTrue();
        JsonNode adminDetail = getJson(token, "/api/v1/admin/products/" + productId, 200);
        long primaryCount = 0;
        for (JsonNode image : adminDetail.get("images")) {
            if (image.get("isPrimary").asBoolean()) {
                primaryCount++;
                assertThat(image.get("id").asLong()).isEqualTo(thirdImage.get("id").asLong());
            }
        }
        assertThat(primaryCount).isEqualTo(1);
        Map<String, Object> clearOnlyPrimary = new LinkedHashMap<>();
        clearOnlyPrimary.put("altText", "Third photo");
        clearOnlyPrimary.put("productColorId", pc);
        clearOnlyPrimary.put("displayOrder", 0);
        clearOnlyPrimary.put("isPrimary", false);
        // Clearing this primary promotes another image, keeping exactly one primary.
        JsonNode demoted = putJson(
                token, "/api/v1/admin/products/" + productId + "/images/" + thirdImage.get("id").asLong(),
                clearOnlyPrimary, 200);
        assertThat(demoted.get("isPrimary").asBoolean()).isFalse();
        JsonNode afterDemote = getJson(token, "/api/v1/admin/products/" + productId, 200);
        long primaries = 0;
        for (JsonNode image : afterDemote.get("images")) {
            if (image.get("isPrimary").asBoolean()) {
                primaries++;
            }
        }
        assertThat(primaries).isEqualTo(1);
        // Deleting the primary promotes the next ordered image.
        long currentPrimaryId = 0;
        for (JsonNode image : afterDemote.get("images")) {
            if (image.get("isPrimary").asBoolean()) {
                currentPrimaryId = image.get("id").asLong();
            }
        }
        deleteExpect(token, "/api/v1/admin/products/" + productId + "/images/" + currentPrimaryId, 204);
        JsonNode afterDelete = getJson(token, "/api/v1/admin/products/" + productId, 200);
        long primariesAfterDelete = 0;
        for (JsonNode image : afterDelete.get("images")) {
            if (image.get("isPrimary").asBoolean()) {
                primariesAfterDelete++;
            }
        }
        assertThat(primariesAfterDelete).isEqualTo(1);

        // Product colour with stock movements cannot be removed; variant with movements is deactivated, not deleted.
        assertThat(performJson("DELETE", "/api/v1/admin/products/" + productId + "/colors/" + pc, token, null, 409)
                        .getResponse().getContentAsString()).contains("RESOURCE_IN_USE");
        deleteExpect(token, "/api/v1/admin/products/" + productId + "/variants/" + variantId, 204);
        JsonNode afterVariantDelete = getJson(token, "/api/v1/admin/products/" + productId, 200);
        assertThat(afterVariantDelete.get("variants")).hasSize(1);
        assertThat(afterVariantDelete.get("variants").get(0).get("isActive").asBoolean()).isFalse();
        // The never-published draft with a movement cannot be deleted.
        assertThat(performJson("DELETE", "/api/v1/admin/products/" + productId, token, null, 409)
                        .getResponse().getContentAsString()).contains("RESOURCE_IN_USE");

        // A plain draft with images deletes cleanly and removes its stored objects.
        JsonNode cleanDraft = createProduct(token, rootId, "Clean Draft " + UNIQUE, unique("clean-draft"), "500.00", false);
        long cleanId = cleanDraft.get("id").asLong();
        long cleanPc = attachColor(token, cleanId, colorId);
        JsonNode cleanImage = uploadImage(token, cleanId, pngBytes(), "clean.png", "image/png", cleanPc);
        long unusedVariantSize = createSize(token, unique("CV").toUpperCase(), "Clean Variant Size", 280);
        JsonNode cleanVariant = addVariant(
                token, cleanId, cleanPc, unusedVariantSize, unique("CLEAN-SKU").toUpperCase(), null, 0);
        // Variant with no movements deletes outright.
        deleteExpect(token, "/api/v1/admin/products/" + cleanId + "/variants/"
                + cleanVariant.get("variantId").asLong(), 204);
        String imageUrl = cleanImage.get("url").asString();
        deleteExpect(token, "/api/v1/admin/products/" + cleanId, 204);
        mockMvc.perform(get(imageUrl)).andExpect(status().isNotFound());
        // The category still owns the earlier drafts, so it cannot be deleted yet.
        assertThat(performJson("DELETE", "/api/v1/admin/categories/" + rootId, token, null, 409)
                        .getResponse().getStatus()).isEqualTo(409);

        // Active products cannot be deleted.
        long activeCategoryId = createCategory(token, "Active Cat " + UNIQUE, unique("active-cat"), null);
        PublishedProduct active = createPublishedProduct(
                token, activeCategoryId, "Active " + UNIQUE, unique("active-delete"), "100.00", false,
                colorId, sizeId, null, 0);
        assertThat(performJson("DELETE", "/api/v1/admin/products/" + active.productId(), token, null, 409)
                        .getResponse().getContentAsString()).contains("RESOURCE_IN_USE");
    }

    @Test
    void search_handles_quotes_and_wildcards_safely() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        long categoryId = createCategory(token, "Search " + UNIQUE, unique("search-root"), null);
        long colorId = createColor(token, "Search " + UNIQUE, unique("search-color"), "#223344");
        long sizeId = createSize(token, unique("SS").toUpperCase(), "Search Size", 290);
        String tokenWord = "Zephyr" + UNIQUE;
        PublishedProduct product = createPublishedProduct(
                token, categoryId, tokenWord + " Dress", unique("search-product"), "2500.00", false,
                colorId, sizeId, null, 1);
        String categorySlug = jdbcTemplate.queryForObject(
                "SELECT slug FROM categories WHERE id = ?", String.class, categoryId);
        String base = "/api/v1/products?category=" + categorySlug + "&q=";

        JsonNode hit = getJson(null, base + tokenWord, 200);
        assertThat(hit.get("totalItems").asLong()).isEqualTo(1);
        assertThat(hit.get("items").get(0).get("slug").asString()).isEqualTo(product.slug());

        JsonNode quoted = getJson(null, base + "%22" + tokenWord + "%22", 200);
        assertThat(quoted.get("totalItems").asLong()).isBetween(0L, 1L);
        JsonNode wildcard = getJson(null, base + "%25", 200);
        assertThat(wildcard.get("totalItems").asLong()).isZero();
        JsonNode wildcardMiddle = getJson(null, base + tokenWord.substring(0, 4) + "%25", 200);
        assertThat(wildcardMiddle.get("totalItems").asLong()).isZero();
        JsonNode injection = getJson(null, base + "%27%20OR%201%3D1%20--", 200);
        assertThat(injection.get("totalItems").asLong()).isZero();
        JsonNode underscore = getJson(null, base + "_", 200);
        assertThat(underscore.get("totalItems").asLong()).isZero();

        // Admin list search uses escaped LIKE and returns the same product.
        JsonNode adminSearch = getJson(token, "/api/v1/admin/products?q=" + tokenWord, 200);
        List<String> adminSlugs = new ArrayList<>();
        for (JsonNode item : adminSearch.get("items")) {
            adminSlugs.add(item.get("slug").asString());
        }
        assertThat(adminSlugs).contains(product.slug());
        JsonNode adminWildcard = getJson(token, "/api/v1/admin/products?q=%25", 200);
        assertThat(adminWildcard.get("totalItems").asLong()).isZero();
    }

    @Test
    void card_and_detail_reads_use_a_constant_number_of_queries() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        String categorySlug = unique("query-root");
        long categoryId = createCategory(token, "Query " + UNIQUE, categorySlug, null);
        long colorA = createColor(token, "Query A " + UNIQUE, unique("query-a"), "#111111");
        long colorB = createColor(token, "Query B " + UNIQUE, unique("query-b"), "#222222");
        long sizeA = createSize(token, unique("QA").toUpperCase(), "Query A", 300);
        long sizeB = createSize(token, unique("QB").toUpperCase(), "Query B", 310);
        List<PublishedProduct> products = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            String slug = unique("query-product-" + index);
            JsonNode draft = createProduct(
                    token, categoryId, "Query Product " + index + " " + UNIQUE, slug, (1000 + index * 100) + ".00", false);
            long productId = draft.get("id").asLong();
            long pcA = attachColor(token, productId, colorA);
            long pcB = attachColor(token, productId, colorB);
            addVariant(token, productId, pcA, sizeA, unique("QSKU").toUpperCase(), null, 4);
            addVariant(token, productId, pcB, sizeB, unique("QSKU").toUpperCase(), "1100.00", 6);
            uploadImage(token, productId, pngBytes(), "one.png", "image/png", pcA);
            uploadImage(token, productId, pngBytes(), "two.png", "image/png", pcB);
            JsonNode published = publishProduct(token, draft);
            products.add(new PublishedProduct(
                    productId, slug, pcA, 0, published));
        }
        SessionFactory sessionFactory = entityManagerFactory.unwrap(SessionFactory.class);
        Statistics statistics = sessionFactory.getStatistics();

        statistics.clear();
        JsonNode pageOne = parse(mockMvc.perform(get("/api/v1/products?category=" + categorySlug + "&pageSize=1"))
                .andExpect(status().isOk())
                .andReturn());
        long queriesForOne = statistics.getPrepareStatementCount();
        statistics.clear();
        JsonNode pageThree = parse(mockMvc.perform(get("/api/v1/products?category=" + categorySlug + "&pageSize=3"))
                .andExpect(status().isOk())
                .andReturn());
        long queriesForThree = statistics.getPrepareStatementCount();
        assertThat(pageOne.get("items")).hasSize(1);
        assertThat(pageThree.get("items")).hasSize(3);
        assertThat(queriesForOne).isLessThanOrEqualTo(12);
        assertThat(queriesForThree).isEqualTo(queriesForOne);

        statistics.clear();
        JsonNode detail = parse(mockMvc.perform(get("/api/v1/products/" + products.getFirst().slug()))
                .andExpect(status().isOk())
                .andReturn());
        long detailQueries = statistics.getPrepareStatementCount();
        assertThat(detail.get("colors")).hasSize(2);
        assertThat(detail.get("images")).hasSize(2);
        assertThat(detailQueries).isLessThanOrEqualTo(10);
    }

    private List<String> slugsOf(String path) throws Exception {
        JsonNode page = getJson(null, path, 200);
        List<String> slugs = new ArrayList<>();
        for (JsonNode item : page.get("items")) {
            slugs.add(item.get("slug").asString());
        }
        return slugs;
    }

    private String colorSlug(long colorId) {
        return jdbcTemplate.queryForObject("SELECT slug FROM colors WHERE id = ?", String.class, colorId);
    }

    private String sizeCode(long sizeId) {
        return jdbcTemplate.queryForObject("SELECT code FROM sizes WHERE id = ?", String.class, sizeId);
    }

    private static Map<String, Object> body(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            map.put((String) pairs[index], pairs[index + 1]);
        }
        return map;
    }

    @SuppressWarnings("unused")
    private static String utf8(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
