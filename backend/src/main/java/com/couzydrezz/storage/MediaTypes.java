package com.couzydrezz.storage;

import java.util.Locale;
import java.util.Optional;

/** Content types for the three allowed image formats (Sections 7.11, 12.6). */
public final class MediaTypes {

    public static final String JPEG = "image/jpeg";
    public static final String PNG = "image/png";
    public static final String WEBP = "image/webp";

    private MediaTypes() {}

    public static String extractExtension(String key) {
        int dot = key.lastIndexOf('.');
        return dot < 0 ? "" : key.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static Optional<String> forKey(String key) {
        return switch (extractExtension(key)) {
            case "jpg" -> Optional.of(JPEG);
            case "png" -> Optional.of(PNG);
            case "webp" -> Optional.of(WEBP);
            default -> Optional.empty();
        };
    }

    public static String extensionForContentType(String contentType) {
        return switch (contentType) {
            case JPEG -> "jpg";
            case PNG -> "png";
            case WEBP -> "webp";
            default -> throw new IllegalArgumentException("Unsupported image type");
        };
    }
}
