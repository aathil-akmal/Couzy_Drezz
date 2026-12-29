package com.couzydrezz.common.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.json.JsonMapper;

/**
 * Canonical request hashing for idempotency keys (Sections 7.1 and 9.9). The
 * hash covers the HTTP method, path and canonicalised (key-sorted) request
 * body so a retry with any changed field is detected.
 */
public final class IdempotencyHasher {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private IdempotencyHasher() {}

    public static String hash(String method, String path, Map<String, ?> body) {
        Map<String, Object> sorted = new TreeMap<>();
        if (body != null) {
            sorted.putAll(body);
        }
        String canonicalBody = MAPPER.writeValueAsString(sorted);
        String canonical = (method == null ? "" : method.trim().toUpperCase())
                + "\n"
                + (path == null ? "" : path.trim())
                + "\n"
                + canonicalBody;
        return sha256Hex(canonical);
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
