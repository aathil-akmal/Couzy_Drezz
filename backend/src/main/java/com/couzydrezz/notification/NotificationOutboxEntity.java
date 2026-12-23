package com.couzydrezz.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Row in {@code notification_outbox} (Section 4.11): transactional e-mail outbox. */
@Entity
@Table(name = "notification_outbox")
public class NotificationOutboxEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "channel", nullable = false, length = 20)
    private String channel = "EMAIL";

    @Column(name = "template_code", nullable = false, length = 60)
    private String templateCode;

    @Column(name = "recipient", nullable = false, length = 254)
    private String recipient;

    @Column(name = "subject", nullable = false, length = 200)
    private String subject;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "json")
    private String payload;

    @Column(name = "dedup_key", length = 191, unique = true)
    private String dedupKey;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "scheduled_at", nullable = false)
    private Instant scheduledAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected NotificationOutboxEntity() {}

    public NotificationOutboxEntity(
            String templateCode,
            String recipient,
            String subject,
            String payload,
            String dedupKey,
            Instant now) {
        this.channel = "EMAIL";
        this.templateCode = templateCode;
        this.recipient = recipient;
        this.subject = subject;
        this.payload = payload;
        this.dedupKey = dedupKey;
        this.status = "PENDING";
        this.attempts = 0;
        this.scheduledAt = now;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public String getChannel() {
        return channel;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public String getRecipient() {
        return recipient;
    }

    public String getSubject() {
        return subject;
    }

    public String getPayload() {
        return payload;
    }

    public String getDedupKey() {
        return dedupKey;
    }

    public String getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getScheduledAt() {
        return scheduledAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void markSent(Instant now) {
        this.status = "SENT";
        this.attempts += 1;
        this.sentAt = now;
        this.lastError = null;
        this.updatedAt = now;
        scrubPayload();
    }

    /**
     * Marks a terminal delivery failure and clears the payload. Phase 5 retries
     * must keep the payload during interim attempts and call this only after the
     * final failed attempt.
     */
    public void markFailed(String error, Instant now) {
        this.status = "FAILED";
        this.attempts += 1;
        String truncated = error == null ? "Delivery failed." : error;
        this.lastError = truncated.length() > 500 ? truncated.substring(0, 500) : truncated;
        this.updatedAt = now;
        scrubPayload();
    }

    private void scrubPayload() {
        this.payload = "{}";
    }
}
