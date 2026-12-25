package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.storage.StoragePort;
import com.couzydrezz.support.TestSupport;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

class UploadIntegrationTest extends AbstractCatalogIntegrationTest {

    @Autowired
    private StoragePort storagePort;

    private record ProductFixture(long productId, long productColorId) {}

    private ProductFixture draftWithColour(String token) throws Exception {
        long categoryId = createCategory(token, "Upload " + UNIQUE, unique("upload-cat"), null);
        long colorId = createColor(token, "Upload " + UNIQUE, unique("upload-col"), "#ABCDEF");
        JsonNode draft = createProduct(token, categoryId, "Upload Product " + UNIQUE, unique("upload-prod"), "1000.00", false);
        long productId = draft.get("id").asLong();
        long pc = attachColor(token, productId, colorId);
        return new ProductFixture(productId, pc);
    }

    @Test
    void stored_keys_never_use_client_filenames_and_metadata_is_stripped() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        ProductFixture fixture = draftWithColour(token);
        long productId = fixture.productId();

        String pngMarker = "SECRETPNGMETADATA" + UNIQUE;
        JsonNode png = parse(upload(
                token, productId, pngWithMetadata(pngMarker), "../My Private Client Photo.png", "image/png",
                "Studio shot", fixture.productColorId(), true, 201));
        String pngKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM product_images WHERE id = ?", String.class, png.get("id").asLong());
        assertThat(pngKey).matches("products/" + productId + "/[0-9a-f]{32}\\.png");
        assertThat(pngKey).doesNotContain("Private").doesNotContain("Client").doesNotContain("..");
        assertThat(png.get("url").asString()).isEqualTo("/api/v1/media/" + pngKey);
        MvcResult pngResponse = mockMvc.perform(get(png.get("url").asString()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(pngResponse.getResponse().getContentType()).startsWith("image/png");
        byte[] pngStored = pngResponse.getResponse().getContentAsByteArray();
        assertThat(new String(pngStored, StandardCharsets.ISO_8859_1)).doesNotContain(pngMarker);
        assertThat(pngStored[0]).isEqualTo((byte) 0x89);
        assertThat(pngStored.length).isLessThan(pngWithMetadata(pngMarker).length);

        String exifMarker = "SECRETEXIFMARKER" + UNIQUE;
        JsonNode jpeg = parse(upload(
                token, productId, jpegWithExif(exifMarker), "client-name.jpeg", "image/jpeg",
                "Outdoor shot", fixture.productColorId(), false, 201));
        String jpegKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM product_images WHERE id = ?", String.class, jpeg.get("id").asLong());
        assertThat(jpegKey).matches("products/" + productId + "/[0-9a-f]{32}\\.jpg");
        assertThat(jpegKey).doesNotContain("client-name");
        MvcResult jpegResponse = mockMvc.perform(get(jpeg.get("url").asString()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(jpegResponse.getResponse().getContentType()).startsWith("image/jpeg");
        byte[] jpegStored = jpegResponse.getResponse().getContentAsByteArray();
        assertThat(new String(jpegStored, StandardCharsets.ISO_8859_1)).doesNotContain(exifMarker).doesNotContain("Exif");
        assertThat(jpegStored[0] & 0xFF).isEqualTo(0xFF);
        assertThat(jpegStored[1] & 0xFF).isEqualTo(0xD8);

        String webpMarker = "SECRETWEBPMETA" + UNIQUE;
        JsonNode webp = parse(upload(
                token, productId, webpWithExif(webpMarker), "banner.webp", "image/webp",
                "WebP shot", fixture.productColorId(), false, 201));
        String webpKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM product_images WHERE id = ?", String.class, webp.get("id").asLong());
        assertThat(webpKey).matches("products/" + productId + "/[0-9a-f]{32}\\.webp");
        MvcResult webpResponse = mockMvc.perform(get(webp.get("url").asString()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(webpResponse.getResponse().getContentType()).startsWith("image/webp");
        byte[] webpStored = webpResponse.getResponse().getContentAsByteArray();
        assertThat(new String(webpStored, StandardCharsets.ISO_8859_1)).doesNotContain(webpMarker).doesNotContain("EXIF");
        assertThat(new String(Arrays.copyOfRange(webpStored, 0, 4), StandardCharsets.US_ASCII)).isEqualTo("RIFF");
        assertThat(new String(Arrays.copyOfRange(webpStored, 8, 12), StandardCharsets.US_ASCII)).isEqualTo("WEBP");

        // Content sniffing chooses the real format, not the filename or declared content type.
        JsonNode sniffed = parse(upload(
                token, productId, pngBytes(), "misleading-name.jpg", "image/jpeg",
                "Real PNG", fixture.productColorId(), false, 201));
        String sniffedKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM product_images WHERE id = ?", String.class, sniffed.get("id").asLong());
        assertThat(sniffedKey).endsWith(".png").doesNotContain("misleading");
    }

    @Test
    void upload_rejects_spoofed_files_oversize_payloads_and_invalid_fields() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        ProductFixture fixture = draftWithColour(token);
        long productId = fixture.productId();

        byte[] text = "This is definitely not an image".getBytes(StandardCharsets.UTF_8);
        MvcResult spoofed = upload(
                token, productId, text, "evil.jpg", "image/jpeg", "Spoofed", null, true, 415);
        assertThat(parse(spoofed).get("code").asString()).isEqualTo("UNSUPPORTED_MEDIA_TYPE");
        MvcResult spoofedPng = upload(
                token, productId, "GIF89a-not-allowed".getBytes(StandardCharsets.UTF_8), "evil.png", "image/png",
                "Spoofed", null, true, 415);
        assertThat(parse(spoofedPng).get("code").asString()).isEqualTo("UNSUPPORTED_MEDIA_TYPE");
        MvcResult spoofedWebp = upload(
                token, productId, text, "evil.webp", "image/webp", "Spoofed", null, true, 415);
        assertThat(parse(spoofedWebp).get("code").asString()).isEqualTo("UNSUPPORTED_MEDIA_TYPE");
        MvcResult gif = upload(
                token, productId, "GIF89a1234".getBytes(StandardCharsets.UTF_8), "anim.gif", "image/gif",
                "GIF", null, true, 415);
        assertThat(parse(gif).get("code").asString()).isEqualTo("UNSUPPORTED_MEDIA_TYPE");

        byte[] oversize = new byte[5 * 1024 * 1024 + 1];
        byte[] png = pngBytes();
        System.arraycopy(png, 0, oversize, 0, 8);
        MvcResult tooLarge = upload(
                token, productId, oversize, "big.png", "image/png", "Big", null, true, 413);
        assertThat(parse(tooLarge).get("code").asString()).isEqualTo("FILE_TOO_LARGE");

        MvcResult empty = upload(
                token, productId, new byte[0], "empty.png", "image/png", "Empty", null, true, 400);
        assertThat(parse(empty).get("code").asString()).isEqualTo("VALIDATION_FAILED");

        MvcResult blankAlt = upload(
                token, productId, pngBytes(), "ok.png", "image/png", "   ", null, true, 400);
        assertThat(parse(blankAlt).get("code").asString()).isEqualTo("VALIDATION_FAILED");

        MvcResult missingFile = mockMvc.perform(
                        multipart("/api/v1/admin/products/" + productId + "/images")
                                .param("altText", "No file")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(parse(missingFile).get("code").asString()).isEqualTo("VALIDATION_FAILED");

        MvcResult badColour = upload(
                token, productId, pngBytes(), "ok.png", "image/png", "Bad colour", 999999999L, true, 404);
        assertThat(parse(badColour).get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");

        Integer storedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product_images WHERE product_id = ?", Integer.class, productId);
        assertThat(storedCount).isZero();
    }

    @Test
    void media_route_serves_stored_images_and_rejects_traversal_and_unknown_keys() throws Exception {
        TestSupport.CustomerSession admin = adminSession();
        String token = admin.accessToken();
        ProductFixture fixture = draftWithColour(token);
        long productId = fixture.productId();
        JsonNode uploaded = uploadImage(token, productId, pngBytes(), "photo.png", "image/png", fixture.productColorId());
        String url = uploaded.get("url").asString();

        MvcResult served = mockMvc.perform(get(url)).andExpect(status().isOk()).andReturn();
        assertThat(served.getResponse().getContentType()).startsWith("image/png");
        assertThat(served.getResponse().getHeader("Cache-Control")).contains("immutable");

        MvcResult missing = mockMvc.perform(get("/api/v1/media/products/" + productId + "/deadbeef.png"))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(parse(missing).get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");

        MvcResult wrongExtension = mockMvc.perform(get("/api/v1/media/products/" + productId + "/evil.exe"))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(parse(wrongExtension).get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");

        MvcResult dotFile = mockMvc.perform(get("/api/v1/media/products/" + productId + "/..png"))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(parse(dotFile).get("code").asString()).isEqualTo("RESOURCE_NOT_FOUND");

        MvcResult encodedTraversal = mockMvc.perform(
                        get("/api/v1/media/products/..%2F..%2Fetc/passwd"))
                .andReturn();
        assertThat(encodedTraversal.getResponse().getStatus()).isBetween(400, 499);
        assertThat(encodedTraversal.getResponse().getStatus()).isNotEqualTo(200);

        // The local adapter itself refuses traversal and keys outside its allowlist.
        assertThat(storagePort.get("../secret.jpg")).isEmpty();
        assertThat(storagePort.get("products/../secret.jpg")).isEmpty();
        assertThat(storagePort.get("products/1/..png")).isEmpty();
        assertThatThrownBy(() -> storagePort.put("../escape.png", pngBytes()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storagePort.put("products/1/../../escape.png", pngBytes()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.exists(Path.of("target/test-uploads").resolve("../escape.png"))).isFalse();
    }
}
