package com.couzydrezz.notification;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/** Test sender that captures queued messages so tests can read reset links. */
public class CapturingNotificationSender implements NotificationSender {

    private final List<NotificationMessage> messages = new CopyOnWriteArrayList<>();

    @Override
    public void send(NotificationMessage message) {
        messages.add(message);
    }

    public List<NotificationMessage> messages() {
        return List.copyOf(messages);
    }

    public Optional<NotificationMessage> lastPasswordReset() {
        return messages.stream()
                .filter(message -> "PASSWORD_RESET".equals(message.templateCode()))
                .reduce((first, second) -> second);
    }

    public void clear() {
        messages.clear();
    }
}
