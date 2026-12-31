package com.couzydrezz.notification;

import com.couzydrezz.notification.api.NotificationPort;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes outbox rows inside the caller's business transaction (Section 4.11).
 * The after-commit dispatcher hands the row to the configured
 * {@link NotificationSender}.
 */
@Service
public class NotificationOutboxService implements NotificationPort {

    private final NotificationOutboxRepository repository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public NotificationOutboxService(
            NotificationOutboxRepository repository, ApplicationEventPublisher eventPublisher, Clock clock) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public Long enqueuePasswordReset(long userId, String recipient, String resetUrl, String tokenHashPrefix) {
        Instant now = clock.instant();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("resetUrl", resetUrl);
        payload.put("expiresInMinutes", 30);
        String json = jsonMapper.writeValueAsString(payload);
        String dedupKey = "password_reset:" + userId + ":" + tokenHashPrefix;
        NotificationOutboxEntity entity = new NotificationOutboxEntity(
                "PASSWORD_RESET",
                recipient,
                "Reset your Couzy Drezz password",
                json,
                dedupKey,
                now);
        NotificationOutboxEntity saved = repository.saveAndFlush(entity);
        eventPublisher.publishEvent(new NotificationQueuedEvent(saved.getId()));
        return saved.getId();
    }

    /**
     * Queues an order-lifecycle notification row in the caller's transaction
     * (Section 10.8). Phase 4A deliberately does not publish
     * {@link NotificationQueuedEvent}: there is no order-event delivery until
     * Phase 5, so the row stays PENDING for the future outbox-drain job. The
     * payload carries references, totals and statuses only, never secrets or
     * card data. Repeating the same dedup key is a no-op.
     */
    @Transactional
    public Long enqueueOrderEvent(
            String templateCode,
            String recipient,
            String subject,
            Map<String, Object> payload,
            String dedupKey) {
        if (recipient == null || recipient.isBlank()) {
            return null;
        }
        var existing = repository.findByDedupKey(dedupKey);
        if (existing.isPresent()) {
            return existing.get().getId();
        }
        Instant now = clock.instant();
        String json = jsonMapper.writeValueAsString(payload == null ? Map.of() : payload);
        NotificationOutboxEntity entity = new NotificationOutboxEntity(
                templateCode, recipient.trim(), subject, json, dedupKey, now);
        return repository.saveAndFlush(entity).getId();
    }
}
