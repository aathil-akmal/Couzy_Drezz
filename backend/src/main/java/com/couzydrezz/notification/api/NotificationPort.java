package com.couzydrezz.notification.api;

import java.util.Map;

/**
 * Published notification outbox operations (Section 4.11). Other modules queue
 * rows inside their business transaction through this port; delivery is owned
 * by the notification module.
 */
public interface NotificationPort {

    Long enqueuePasswordReset(long userId, String recipient, String resetUrl, String tokenHashPrefix);

    /**
     * Queues an order-lifecycle notification row in the caller's transaction
     * (Section 10.8). Phase 4A stores rows PENDING without dispatching them;
     * delivery arrives in Phase 5.
     */
    Long enqueueOrderEvent(
            String templateCode,
            String recipient,
            String subject,
            Map<String, Object> payload,
            String dedupKey);
}
