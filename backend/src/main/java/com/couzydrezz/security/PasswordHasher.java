package com.couzydrezz.security;

import com.couzydrezz.config.AuthProperties;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * BCrypt hashing at the configured cost (12 by default) plus a dummy hash
 * comparison used for unknown-email logins so response timing does not reveal
 * whether an account exists (Section 8.3).
 */
@Component
public class PasswordHasher {

    private static final String DUMMY_SECRET = "couzy-drezz-dummy-timing-equalisation-value";

    private final BCryptPasswordEncoder encoder;
    private final int cost;
    private final String dummyHash;

    public PasswordHasher(AuthProperties properties) {
        int configuredCost = properties.bcryptCost() <= 0 ? 12 : properties.bcryptCost();
        if (configuredCost < 4 || configuredCost > 31) {
            throw new IllegalStateException("app.auth.bcrypt-cost / BCRYPT_COST must be between 4 and 31.");
        }
        this.cost = configuredCost;
        this.encoder = new BCryptPasswordEncoder(configuredCost);
        this.dummyHash = encoder.encode(DUMMY_SECRET);
    }

    public String hash(String rawPassword) {
        return encoder.encode(safeForBcrypt(rawPassword));
    }

    public boolean matches(String rawPassword, String passwordHash) {
        if (rawPassword == null || passwordHash == null) {
            return false;
        }
        try {
            return encoder.matches(safeForBcrypt(rawPassword), passwordHash);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    /** Performs a full-cost comparison that is discarded; used when the email is unknown. */
    public void matchesDummy(String rawPassword) {
        try {
            encoder.matches(safeForBcrypt(rawPassword), dummyHash);
        } catch (IllegalArgumentException ignored) {
            encoder.matches(DUMMY_SECRET, dummyHash);
        }
    }

    public int cost() {
        return cost;
    }

    /** BCrypt consumes at most 72 bytes; truncate at a character boundary without throwing. */
    static String safeForBcrypt(String value) {
        if (value == null) {
            return "";
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= PasswordPolicy.MAX_BYTES) {
            return value;
        }
        int maxChars = value.length();
        while (maxChars > 0
                && value.substring(0, maxChars).getBytes(StandardCharsets.UTF_8).length > PasswordPolicy.MAX_BYTES) {
            maxChars--;
        }
        return value.substring(0, maxChars);
    }
}
