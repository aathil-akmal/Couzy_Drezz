package com.couzydrezz.storage;

import java.util.regex.Pattern;

/** Allowlist for generated storage keys; rejects traversal and absolute paths. */
public final class SafeStorageKey {

    private static final Pattern PATTERN =
            Pattern.compile("^[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*\\.(jpg|png|webp)$");

    private SafeStorageKey() {}

    public static boolean isValid(String key) {
        return key != null && PATTERN.matcher(key).matches();
    }

    public static String stripLeadingSlash(String key) {
        if (key == null) {
            return null;
        }
        String result = key;
        while (result.startsWith("/")) {
            result = result.substring(1);
        }
        return result;
    }
}
