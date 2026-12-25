package com.couzydrezz.notification;

import java.util.Map;

/** A queued notification handed to a {@link NotificationSender}. */
public record NotificationMessage(
        Long outboxId,
        String templateCode,
        String recipient,
        String subject,
        Map<String, Object> payload) {

    public NotificationMessage {
        payload = payload == null ? Map.of() : Map.copyOf(payload);
    }
}
