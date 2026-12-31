package com.couzydrezz.payment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

/** One refund row in {@code refunds} (Sections 4.6, 7.15 and 9.6). */
@Entity
@Table(name = "refunds")
public class RefundEntity {

    public static final String STATUS_REQUESTED = "REQUESTED";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_MANUAL_PENDING = "MANUAL_PENDING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    public static final String MODE_API = "API";
    public static final String MODE_MANUAL = "MANUAL";

    public static final String ORIGIN_ADMIN = "ADMIN";
    public static final String ORIGIN_CUSTOMER = "CUSTOMER";
    public static final String ORIGIN_SYSTEM = "SYSTEM";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_id", nullable = false)
    private Long paymentId;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "idempotency_key", nullable = false, length = 64, unique = true)
    private String idempotencyKey;

    @Column(name = "idempotency_request_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String idempotencyRequestHash;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3, columnDefinition = "char(3)")
    private String currency;

    @Column(name = "mode", nullable = false, length = 20)
    private String mode;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "origin", nullable = false, length = 20)
    private String origin;

    @Column(name = "provider_reference", length = 191)
    private String providerReference;

    @Column(name = "provider_status", length = 50)
    private String providerStatus;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "requested_by_user_id")
    private Long requestedByUserId;

    @Column(name = "confirmed_by_user_id")
    private Long confirmedByUserId;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    protected RefundEntity() {}

    public RefundEntity(
            Long paymentId,
            Long orderId,
            String idempotencyKey,
            String idempotencyRequestHash,
            BigDecimal amount,
            String currency,
            String mode,
            String status,
            String reason,
            String note,
            String origin,
            Long requestedByUserId,
            Instant now) {
        this.paymentId = paymentId;
        this.orderId = orderId;
        this.idempotencyKey = idempotencyKey;
        this.idempotencyRequestHash = idempotencyRequestHash;
        this.amount = amount;
        this.currency = currency;
        this.mode = mode;
        this.status = status;
        this.reason = reason;
        this.note = note;
        this.origin = origin;
        this.requestedByUserId = requestedByUserId;
        this.createdAt = now;
        this.updatedAt = now;
        this.version = 0;
    }

    public Long getId() {
        return id;
    }

    public Long getPaymentId() {
        return paymentId;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getIdempotencyRequestHash() {
        return idempotencyRequestHash;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getMode() {
        return mode;
    }

    public String getStatus() {
        return status;
    }

    public String getReason() {
        return reason;
    }

    public String getOrigin() {
        return origin;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public String getProviderStatus() {
        return providerStatus;
    }

    public String getNote() {
        return note;
    }

    public Long getRequestedByUserId() {
        return requestedByUserId;
    }

    public Long getConfirmedByUserId() {
        return confirmedByUserId;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public int getVersion() {
        return version;
    }

    public void markProcessing(String providerReference, String providerStatus, Instant now) {
        this.status = STATUS_PROCESSING;
        if (providerReference != null && !providerReference.isBlank()) {
            this.providerReference = providerReference.length() > 191 ? providerReference.substring(0, 191) : providerReference;
        }
        this.providerStatus = truncate(providerStatus, 50);
        this.updatedAt = now;
    }

    public void updateProviderStatus(String providerStatus, Instant now) {
        this.providerStatus = truncate(providerStatus, 50);
        this.updatedAt = now;
    }

    public void markFailed(String providerStatus, Instant now) {
        this.status = STATUS_FAILED;
        this.providerStatus = truncate(providerStatus, 50);
        this.updatedAt = now;
    }

    public void markCompleted(Long confirmedByUserId, String providerStatus, Instant now) {
        this.status = STATUS_COMPLETED;
        if (confirmedByUserId != null) {
            this.confirmedByUserId = confirmedByUserId;
        }
        this.providerStatus = truncate(providerStatus, 50);
        this.confirmedAt = now;
        this.updatedAt = now;
    }

    public void markCancelled(Instant now) {
        this.status = STATUS_CANCELLED;
        this.updatedAt = now;
    }

    public void setNote(String note) {
        this.note = truncate(note, 500);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
