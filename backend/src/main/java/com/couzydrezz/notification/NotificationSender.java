package com.couzydrezz.notification;

/** Delivery port for queued e-mails. SMTP delivery is wired in Phase 5. */
public interface NotificationSender {

    void send(NotificationMessage message);
}
