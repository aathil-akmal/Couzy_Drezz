package com.couzydrezz.security;

import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * Password rules from Section 8.3: minimum 8 characters, at least one letter
 * and one digit, maximum 72 bytes for BCrypt.
 */
public final class PasswordPolicy {

    public static final int MIN_CHARACTERS = 8;
    public static final int MAX_BYTES = 72;

    private PasswordPolicy() {}

    /** Validates a new password; failures are 400 VALIDATION_FAILED with a field error. */
    public static void validate(String password, String fieldName) {
        String message = violationMessage(password);
        if (message != null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "Validation failed",
                    "One or more fields are invalid.",
                    List.of(new FieldViolation(fieldName, message)));
        }
    }

    /** Returns the rule violated, or {@code null} when the password is acceptable. */
    public static String violationMessage(String password) {
        if (password == null || password.isEmpty()) {
            return "Password is required.";
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return "Password must be at most 72 bytes.";
        }
        if (password.length() < MIN_CHARACTERS) {
            return "Password must be at least 8 characters.";
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (int index = 0; index < password.length(); index++) {
            char current = password.charAt(index);
            if (Character.isLetter(current)) {
                hasLetter = true;
            } else if (Character.isDigit(current)) {
                hasDigit = true;
            }
        }
        if (!hasLetter || !hasDigit) {
            return "Password must contain at least one letter and one digit.";
        }
        return null;
    }
}
