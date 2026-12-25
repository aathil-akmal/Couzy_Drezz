package com.couzydrezz.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

class NotificationOutboxDispatcherTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final String RESET_URL = "http://localhost:5173/reset-password?token=secret-reset-token";
    private static final String PAYLOAD =
            "{\"resetUrl\":\"" + RESET_URL + "\",\"expiresInMinutes\":30}";

    @Test
    void successful_delivery_scrubs_the_reset_link_from_the_outbox_payload() {
        NotificationOutboxRepository repository = mock(NotificationOutboxRepository.class);
        NotificationOutboxEntity entity = pendingEntity();
        when(repository.findById(7L)).thenReturn(Optional.of(entity));
        AtomicReference<NotificationMessage> delivered = new AtomicReference<>();
        NotificationOutboxDispatcher dispatcher = new NotificationOutboxDispatcher(
                repository, delivered::set, Clock.fixed(NOW, ZoneOffset.UTC));

        dispatcher.onNotificationQueued(new NotificationQueuedEvent(7L));

        assertThat(delivered.get()).isNotNull();
        assertThat(delivered.get().payload()).containsEntry("resetUrl", RESET_URL);
        assertThat(entity.getStatus()).isEqualTo("SENT");
        assertThat(entity.getAttempts()).isEqualTo(1);
        assertThat(entity.getPayload()).isEqualTo("{}").doesNotContain(RESET_URL).doesNotContain("secret-reset-token");
        verify(repository).save(entity);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void final_failed_attempt_scrubs_the_reset_link_from_the_outbox_payload(CapturedOutput output) {
        NotificationOutboxRepository repository = mock(NotificationOutboxRepository.class);
        NotificationOutboxEntity entity = pendingEntity();
        when(repository.findById(7L)).thenReturn(Optional.of(entity));
        NotificationSender failingSender = message -> {
            throw new IllegalStateException("SMTP unavailable");
        };
        NotificationOutboxDispatcher dispatcher = new NotificationOutboxDispatcher(
                repository, failingSender, Clock.fixed(NOW, ZoneOffset.UTC));

        dispatcher.onNotificationQueued(new NotificationQueuedEvent(7L));

        assertThat(entity.getStatus()).isEqualTo("FAILED");
        assertThat(entity.getAttempts()).isEqualTo(1);
        assertThat(entity.getPayload()).isEqualTo("{}").doesNotContain(RESET_URL).doesNotContain("secret-reset-token");
        assertThat(entity.getLastError()).isEqualTo("Delivery failed; retry scheduled in a later phase.");
        verify(repository).save(entity);
        assertThat(output.getOut()).doesNotContain(RESET_URL).doesNotContain("secret-reset-token");
    }

    private static NotificationOutboxEntity pendingEntity() {
        return new NotificationOutboxEntity(
                "PASSWORD_RESET",
                "amaya@example.test",
                "Reset your Couzy Drezz password",
                PAYLOAD,
                "password_reset:1:abc123",
                NOW);
    }
}
