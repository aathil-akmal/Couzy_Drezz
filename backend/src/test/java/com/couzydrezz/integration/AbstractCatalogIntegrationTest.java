package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.VALID_PASSWORD;
import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.json;
import static com.couzydrezz.support.TestSupport.login;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/** Shared helpers for Phase 2 catalog and inventory integration tests. */
abstract class AbstractCatalogIntegrationTest extends AbstractMySqlIntegrationTest {

    protected static final String UNIQUE = UUID.randomUUID().toString().substring(0, 8);

    protected String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    protected TestSupport.CustomerSession adminSession() throws Exception {
        String email = uniqueEmail("phase2-admin");
        adminBootstrapService.bootstrap(email, VALID_PASSWORD);
        return login(mockMvc, email, VALID_PASSWORD);
    }

    protected MvcResult performJson(
            String method, String path, String token, Map<String, ?> requestBody, int expectedStatus)
            throws Exception {
        MockHttpServletRequestBuilder builder = switch (method) {
            case "GET" -> get(path);
            case "POST" -> post(path);
            case "PUT" -> put(path);
            case "DELETE" -> delete(path);
            default -> throw new IllegalArgumentException(method);
        };
        if (requestBody != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json(requestBody));
        }
        if (token != null) {
            builder = bearer(builder, token);
        }
        return mockMvc.perform(builder)
                .andExpect(status().is(expectedStatus))
                .andReturn();
    }

    protected JsonNode postJson(String token, String path, Map<String, ?> requestBody, int expectedStatus)
            throws Exception {
        return parse(performJson("POST", path, token, requestBody, expectedStatus));
    }

    protected JsonNode putJson(String token, String path, Map<String, ?> requestBody, int expectedStatus)
            throws Exception {
        return parse(performJson("PUT", path, token, requestBody, expectedStatus));
    }

    protected JsonNode getJson(String token, String path, int expectedStatus) throws Exception {
        return parse(performJson("GET", path, token, null, expectedStatus));
    }

    protected void deleteExpect(String token, String path, int expectedStatus) throws Exception {
        mockMvc.perform(bearer(delete(path), token)).andExpect(status().is(expectedStatus));
    }

    protected long createCategory(String token, String name, String slug, Long parentId) throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("name", name);
        request.put("slug", slug);
        request.put("description", "Test category " + name);
        request.put("parentId", parentId);
        request.put("displayOrder", 10);
        request.put("isActive", true);
        return postJson(token, "/api/v1/admin/categories", request, 201).get("id").asLong();
    }

    protected long createColor(String token, String name, String slug, String hex) throws Exception {
        return postJson(
                        token,
                        "/api/v1/admin/colors",
                        body("name", name, "slug", slug, "hexCode", hex, "isActive", true),
                        201)
                .get("id")
                .asLong();
    }

    protected long createSize(String token, String code, String label, int order) throws Exception {
        return postJson(
                        token,
                        "/api/v1/admin/sizes",
                        body("code", code, "label", label, "displayOrder", order, "isActive", true),
                        201)
                .get("id")
                .asLong();
    }

    protected JsonNode createProduct(
            String token,
            long categoryId,
            String name,
            String slug,
            String basePrice,
            boolean featured) throws Exception {
        return postJson(
                token,
                "/api/v1/admin/products",
                body(
                        "name", name,
                        "slug", slug,
                        "categoryId", categoryId,
                        "shortDescription", "Short " + name,
                        "description", "Full description for " + name,
                        "basePrice", new BigDecimal(basePrice),
                        "currency", "LKR",
                        "isFeatured", featured),
                201);
    }

    protected long attachColor(String token, long productId, long colorId) throws Exception {
        return postJson(
                        token,
                        "/api/v1/admin/products/" + productId + "/colors",
                        body("colorId", colorId),
                        201)
                .get("productColorId")
                .asLong();
    }

    protected JsonNode addVariant(
            String token,
            long productId,
            long productColorId,
            long sizeId,
            String sku,
            String priceOverride,
            int initialStock) throws Exception {
        return postJson(
                token,
                "/api/v1/admin/products/" + productId + "/variants",
                body(
                        "productColorId", productColorId,
                        "sizeId", sizeId,
                        "sku", sku,
                        "priceOverride", priceOverride == null ? null : new BigDecimal(priceOverride),
                        "initialStock", initialStock),
                201);
    }

    protected MvcResult upload(
            String token,
            long productId,
            byte[] bytes,
            String filename,
            String contentType,
            String altText,
            Long productColorId,
            Boolean isPrimary,
            int expectedStatus) throws Exception {
        var request = multipart("/api/v1/admin/products/" + productId + "/images")
                .file(new MockMultipartFile("file", filename, contentType, bytes))
                .param("altText", altText);
        if (productColorId != null) {
            request.param("productColorId", productColorId.toString());
        }
        if (isPrimary != null) {
            request.param("isPrimary", isPrimary.toString());
        }
        request.header("Authorization", "Bearer " + token);
        return mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn();
    }

    protected JsonNode uploadImage(
            String token, long productId, byte[] bytes, String filename, String contentType, Long productColorId)
            throws Exception {
        // Let the service decide primacy: first image becomes primary, later ones do not.
        return parse(upload(
                token, productId, bytes, filename, contentType, "Product photograph", productColorId, null, 201));
    }

    protected static byte[] pngBytes() {
        try {
            BufferedImage image = new BufferedImage(4, 5, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < image.getWidth(); x++) {
                for (int y = 0; y < image.getHeight(); y++) {
                    image.setRGB(x, y, (x * 30 << 16) | (y * 40 << 8) | 120);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** PNG carrying a tEXt chunk with a marker that must be dropped by sanitisation. */
    protected static byte[] pngWithMetadata(String marker) {
        byte[] base = pngBytes();
        byte[] type = "tEXt".getBytes(StandardCharsets.US_ASCII);
        byte[] payload = ("Comment\0" + marker).getBytes(StandardCharsets.ISO_8859_1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // Signature (8) + IHDR chunk (4 len + 4 type + 13 data + 4 crc = 25)
        out.write(base, 0, 33);
        writeInt(out, payload.length);
        out.write(type, 0, 4);
        out.write(payload, 0, payload.length);
        writeInt(out, 0);
        out.write(base, 33, base.length - 33);
        return out.toByteArray();
    }

    protected static byte[] jpegWithExif(String marker) {
        try {
            BufferedImage image = new BufferedImage(4, 5, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            ImageIO.write(image, "jpeg", raw);
            byte[] jpeg = raw.toByteArray();
            byte[] exifPayload = ("Exif\0\0" + marker).getBytes(StandardCharsets.ISO_8859_1);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(0xFF);
            out.write(0xD8);
            out.write(0xFF);
            out.write(0xE1);
            int segmentLength = exifPayload.length + 2;
            out.write((segmentLength >> 8) & 0xFF);
            out.write(segmentLength & 0xFF);
            out.write(exifPayload, 0, exifPayload.length);
            out.write(jpeg, 2, jpeg.length - 2);
            return out.toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    protected static byte[] webpWithExif(String marker) {
        byte[] vp8lData = {0x2F, 0x00, 0x00, 0x00, 0x00};
        byte[] exifData = ("EXIF" + marker).getBytes(StandardCharsets.ISO_8859_1);
        ByteArrayOutputStream chunks = new ByteArrayOutputStream();
        chunks.write('V');
        chunks.write('P');
        chunks.write('8');
        chunks.write('L');
        writeLittleInt(chunks, vp8lData.length);
        chunks.write(vp8lData, 0, vp8lData.length);
        if (vp8lData.length % 2 == 1) {
            chunks.write(0); // RIFF chunks are padded to even lengths.
        }
        writingExif(chunks, exifData);
        byte[] body = chunks.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write('R');
        out.write('I');
        out.write('F');
        out.write('F');
        writeLittleInt(out, body.length + 4);
        out.write('W');
        out.write('E');
        out.write('B');
        out.write('P');
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    private static void writingExif(ByteArrayOutputStream out, byte[] data) {
        out.write('E');
        out.write('X');
        out.write('I');
        out.write('F');
        writeLittleInt(out, data.length);
        out.write(data, 0, data.length);
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write((value >> 24) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write(value & 0xFF);
    }

    private static void writeLittleInt(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 24) & 0xFF);
    }

    protected Map<String, Object> publishBody(JsonNode detail, String status) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", detail.get("name").asString());
        body.put("slug", detail.get("slug").asString());
        body.put("categoryId", detail.get("categoryId").asLong());
        body.put("shortDescription", detail.get("shortDescription").isNull() ? null : detail.get("shortDescription").asString());
        body.put("description", detail.get("description").asString());
        body.put("basePrice", new BigDecimal(detail.get("basePrice").asString()));
        body.put("currency", detail.get("currency").asString());
        body.put("isFeatured", detail.get("isFeatured").asBoolean());
        body.put("status", status);
        body.put("version", detail.get("version").asInt());
        return body;
    }

    protected JsonNode publishProduct(String token, JsonNode detail) throws Exception {
        return putJson(token, "/api/v1/admin/products/" + detail.get("id").asLong(),
                publishBody(detail, "ACTIVE"), 200);
    }

    protected PublishedProduct createPublishedProduct(
            String token,
            long categoryId,
            String name,
            String slug,
            String basePrice,
            boolean featured,
            long colorId,
            long sizeId,
            String priceOverride,
            int initialStock) throws Exception {
        JsonNode detail = createProduct(token, categoryId, name, slug, basePrice, featured);
        long productId = detail.get("id").asLong();
        long productColorId = attachColor(token, productId, colorId);
        JsonNode variant = addVariant(
                token, productId, productColorId, sizeId, "CD-" + UNIQUE + "-" + productId,
                priceOverride, initialStock);
        uploadImage(token, productId, pngBytes(), "photo.png", "image/png", productColorId);
        JsonNode published = publishProduct(token, detail);
        return new PublishedProduct(
                productId, slug, productColorId, variant.get("variantId").asLong(), published);
    }

    protected record PublishedProduct(
            long productId, String slug, long productColorId, long variantId, JsonNode detail) {}

    protected void assertError(MvcResult result, int status, String code) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(status);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(parse(result).get("code").asString()).isEqualTo(code);
    }

    protected Consumer<MvcResult> okJson() {
        return result -> {
            try {
                assertThat(result.getResponse().getStatus()).isEqualTo(200);
                assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
        };
    }

    protected static void expectJsonContent(MvcResult result) throws Exception {
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
    }

    protected static void expectContentType(MvcResult result, String mediaType) {
        content().contentTypeCompatibleWith(mediaType);
    }
}
