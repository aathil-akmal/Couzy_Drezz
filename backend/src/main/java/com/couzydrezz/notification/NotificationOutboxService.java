package com.couzydrezz.notification;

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
public class NotificationOutboxService {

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
}
