package com.couzydrezz.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.couzydrezz.common.exception.ApiException;
import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

    @Test
    void accepts_password_with_letter_digit_and_minimum_length() {
        assertThatCode(() -> PasswordPolicy.validate("Password123", "password")).doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("a1".repeat(4), "password")).doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("a1" + "a".repeat(70), "password")).doesNotThrowAnyException();
    }

    @Test
    void rejects_too_short_password() {
        assertThat(PasswordPolicy.violationMessage("abc1234")).contains("8 characters");
        assertThat(PasswordPolicy.violationMessage("short1")).contains("8 characters");
    }

    @Test
    void rejects_password_without_letter_or_without_digit() {
        assertThat(PasswordPolicy.violationMessage("12345678")).contains("one letter and one digit");
        assertThat(PasswordPolicy.violationMessage("abcdefgh")).contains("one letter and one digit");
    }

    @Test
    void rejects_password_over_72_bytes_including_multibyte_characters() {
        String multibyte = "a1" + "\u00e9".repeat(36);
        assertThat(multibyte.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isGreaterThan(72);
        assertThat(PasswordPolicy.violationMessage(multibyte)).contains("72 bytes");
    }

    @Test
    void validation_failure_is_400_validation_failed_with_field_error() {
        assertThatThrownBy(() -> PasswordPolicy.validate("short", "newPassword"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.getStatus().value()).isEqualTo(400);
                    assertThat(exception.getCode()).isEqualTo("VALIDATION_FAILED");
                    assertThat(exception.getFieldErrors()).hasSize(1);
                    assertThat(exception.getFieldErrors().get(0).field()).isEqualTo("newPassword");
                });
    }
}
