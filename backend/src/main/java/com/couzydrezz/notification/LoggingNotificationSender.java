package com.couzydrezz.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Development sender that records that a message left the outbox without
 * logging the recipient address, payload, reset link or token. Phase 5
 * replaces this adapter with the SMTP provider.
 */
@Component
public class LoggingNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingNotificationSender.class);

    @Override
    public void send(NotificationMessage message) {
        log.info(
                "Notification queued outboxId={} template={} recipient={}",
                message.outboxId(),
                message.templateCode(),
                maskRecipient(message.recipient()));
    }

    static String maskRecipient(String recipient) {
        if (recipient == null || recipient.isBlank()) {
            return "***";
        }
        int at = recipient.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return recipient.charAt(0) + "***" + recipient.substring(at);
    }
}
