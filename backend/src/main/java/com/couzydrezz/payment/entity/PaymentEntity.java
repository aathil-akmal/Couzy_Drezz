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

/** One payment attempt row in {@code payments} (Sections 4.6, 6.6 and 9.2). */
@Entity
@Table(name = "payments")
public class PaymentEntity {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PAID = "PAID";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_CANCELLED = "CANCELLED";
    public static final String STATUS_REFUND_PENDING = "REFUND_PENDING";
    public static final String STATUS_REFUNDED = "REFUNDED";
    public static final String STATUS_CHARGEBACK = "CHARGEBACK";

    public static final String PROVIDER_COD = "COD";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "provider", nullable = false, length = 30)
    private String provider;

    @Column(name = "provider_reference", length = 191, unique = true)
    private String providerReference;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3, columnDefinition = "char(3)")
    private String currency;

    @Column(name = "method_detail", length = 100)
    private String methodDetail;

    @Column(name = "redirect_url", length = 1500)
    private String redirectUrl;

    @Column(name = "failure_code", length = 100)
    private String failureCode;

    @Column(name = "failure_message", length = 500)
    private String failureMessage;

    @Column(name = "provider_refund_reference", length = 191)
    private String providerRefundReference;

    @Column(name = "idempotency_key", nullable = false, length = 64, unique = true)
    private String idempotencyKey;

    @Column(name = "idempotency_request_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String idempotencyRequestHash;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "refunded_at")
    private Instant refundedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    protected PaymentEntity() {}

    public PaymentEntity(
            Long orderId,
            String provider,
            String providerReference,
            BigDecimal amount,
            String currency,
            String idempotencyKey,
            String idempotencyRequestHash,
            Instant now) {
        this.orderId = orderId;
        this.provider = provider;
        this.providerReference = providerReference;
        this.status = STATUS_PENDING;
        this.amount = amount;
        this.currency = currency;
        this.idempotencyKey = idempotencyKey;
        this.idempotencyRequestHash = idempotencyRequestHash;
        this.createdAt = now;
        this.updatedAt = now;
        this.version = 0;
    }

    public Long getId() {
        return id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getProvider() {
        return provider;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public String getStatus() {
        return status;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getMethodDetail() {
        return methodDetail;
    }

    public void setMethodDetail(String methodDetail) {
        this.methodDetail = methodDetail;
    }

    public String getRedirectUrl() {
        return redirectUrl;
    }

    public void setRedirectUrl(String redirectUrl) {
        this.redirectUrl = redirectUrl;
    }

    public String getFailureCode() {
        return failureCode;
    }

    public String getFailureMessage() {
        return failureMessage;
    }

    public String getProviderRefundReference() {
        return providerRefundReference;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getIdempotencyRequestHash() {
        return idempotencyRequestHash;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public Instant getRefundedAt() {
        return refundedAt;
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

    public void markPaid(Instant now) {
        this.status = STATUS_PAID;
        this.paidAt = now;
        this.failureCode = null;
        this.failureMessage = null;
        this.updatedAt = now;
    }

    public void markFailed(String failureCode, String failureMessage, Instant now) {
        this.status = STATUS_FAILED;
        this.failureCode = failureCode;
        this.failureMessage = failureMessage;
        this.updatedAt = now;
    }

    public void markCancelled(Instant now) {
        this.status = STATUS_CANCELLED;
        this.updatedAt = now;
    }

    public void markChargeback(Instant now) {
        this.status = STATUS_CHARGEBACK;
        this.updatedAt = now;
    }

    public void markRefundPending(Instant now) {
        this.status = STATUS_REFUND_PENDING;
        this.updatedAt = now;
    }

    public void markRefunded(Instant now) {
        this.status = STATUS_REFUNDED;
        this.refundedAt = now;
        this.updatedAt = now;
    }

    /** Rejected or withdrawn refund: the payment returns to PAID so a fresh refund can be attempted. */
    public void returnToPaid(Instant now) {
        this.status = STATUS_PAID;
        this.updatedAt = now;
    }

    public void setProviderRefundReference(String providerRefundReference) {
        this.providerRefundReference = providerRefundReference;
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }
}
