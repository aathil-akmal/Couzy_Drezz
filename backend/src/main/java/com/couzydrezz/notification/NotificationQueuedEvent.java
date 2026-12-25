package com.couzydrezz.notification;

/** Published inside the outbox transaction; dispatched after commit. */
public record NotificationQueuedEvent(Long outboxId) {}
