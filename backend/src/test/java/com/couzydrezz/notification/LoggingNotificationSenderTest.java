package com.couzydrezz.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class LoggingNotificationSenderTest {

    @Test
    void logging_sender_masks_recipient_and_never_prints_reset_link_or_payload(CapturedOutput output) {
        LoggingNotificationSender sender = new LoggingNotificationSender();
        String resetUrl = "http://localhost:5173/reset-password?token=very-secret-reset-token-value";
        NotificationMessage message = new NotificationMessage(
                17L,
                "PASSWORD_RESET",
                "amaya@example.com",
                "Reset your Couzy Drezz password",
                Map.of("resetUrl", resetUrl, "expiresInMinutes", 30));

        sender.send(message);

        assertThat(output.getOut())
                .contains("outboxId=17")
                .contains("template=PASSWORD_RESET")
                .contains("recipient=a***@example.com")
                .doesNotContain("amaya@example.com")
                .doesNotContain("very-secret-reset-token-value")
                .doesNotContain("reset-password")
                .doesNotContain("Reset your Couzy Drezz password");
    }

    @Test
    void masking_handles_missing_or_malformed_addresses() {
        assertThat(LoggingNotificationSender.maskRecipient(null)).isEqualTo("***");
        assertThat(LoggingNotificationSender.maskRecipient("")).isEqualTo("***");
        assertThat(LoggingNotificationSender.maskRecipient("no-at-sign")).isEqualTo("***");
        assertThat(LoggingNotificationSender.maskRecipient("@example.com")).isEqualTo("***");
        assertThat(LoggingNotificationSender.maskRecipient("beta@example.com")).isEqualTo("b***@example.com");
    }
}
