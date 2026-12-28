package com.couzydrezz.payment.api;

/** Internal signal that the synthesised webhook dedup key was already stored. */
public class DuplicateWebhookEventException extends RuntimeException {

    public DuplicateWebhookEventException() {
        super("Duplicate webhook event.");
    }
}
