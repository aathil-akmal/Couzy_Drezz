package com.couzydrezz.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Delivers queued messages after the business transaction commits. In Phase 1
 * this invokes the {@link NotificationSender} port; the scheduled outbox drain
 * with retry/backoff for SMTP arrives in Phase 5.
 */
@Component
public class NotificationOutboxDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationOutboxDispatcher.class);

    private final NotificationOutboxRepository repository;
    private final NotificationSender sender;
    private final Clock clock;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public NotificationOutboxDispatcher(
            NotificationOutboxRepository repository, NotificationSender sender, Clock clock) {
        this.repository = repository;
        this.sender = sender;
        this.clock = clock;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onNotificationQueued(NotificationQueuedEvent event) {
        NotificationOutboxEntity entity = repository.findById(event.outboxId()).orElse(null);
        if (entity == null || !"PENDING".equals(entity.getStatus())) {
            return;
        }
        Instant now = clock.instant();
        try {
            NotificationMessage message = new NotificationMessage(
                    entity.getId(),
                    entity.getTemplateCode(),
                    entity.getRecipient(),
                    entity.getSubject(),
                    parsePayload(entity.getPayload()));
            sender.send(message);
            entity.markSent(now);
            repository.save(entity);
        } catch (RuntimeException exception) {
            log.warn("Notification delivery failed outboxId={} template={}", entity.getId(), entity.getTemplateCode());
            entity.markFailed("Delivery failed; retry scheduled in a later phase.", now);
            repository.save(entity);
        }
    }

    private Map<String, Object> parsePayload(String payloadJson) {
        JsonNode node = jsonMapper.readTree(payloadJson);
        Map<String, Object> payload = new LinkedHashMap<>();
        if (node != null && node.isObject()) {
            node.properties().forEach(entry -> {
                JsonNode value = entry.getValue();
                if (value.isIntegralNumber()) {
                    payload.put(entry.getKey(), value.asLong());
                } else if (value.isString()) {
                    payload.put(entry.getKey(), value.asString());
                } else {
                    payload.put(entry.getKey(), value.toString());
                }
            });
        }
        return payload;
    }
}
