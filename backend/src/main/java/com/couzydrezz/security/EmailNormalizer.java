package com.couzydrezz.security;

import java.util.Locale;
import java.util.regex.Pattern;

/** Lowercases and trims e-mail addresses (Section 8.3). */
public final class EmailNormalizer {

    private static final Pattern SIMPLE_EMAIL =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private EmailNormalizer() {}

    public static String normalize(String email) {
        if (email == null) {
            return "";
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValid(String normalizedEmail) {
        return normalizedEmail != null
                && !normalizedEmail.isEmpty()
                && normalizedEmail.length() <= 254
                && SIMPLE_EMAIL.matcher(normalizedEmail).matches();
    }
}
