package com.couzydrezz.payment.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * Gateway port (Section 9.1). Provider-specific payloads and signatures stay
 * inside the adapter; callers see only neutral values.
 */
public interface PaymentGateway {

    /** Uppercase provider key stored on payments and payment_events (for example FAKE). */
    String providerKey();

    String expectedMerchantId();

    String newPaymentReference();

    PaymentRedirect createPayment(PaymentGatewayRequest request);

    PaymentWebhookEvent verifyAndParseWebhook(String rawBody, String contentType, Map<String, String> headers);

    /**
     * Full refund call for an API-mode refund (Section 9.1 and 9.6). Called
     * outside a database transaction. The adapter returns ACCEPTED/PENDING on
     * acceptance and throws {@link PaymentGatewayException} for rejection,
     * timeout/unavailability or when the method must use the manual branch.
     */
    RefundResult refund(RefundRequest request);

    /**
     * Authoritative provider payment state (Section 9.1). Used by the
     * pending-payment sweep and refund follow-up. An adapter without a query
     * API returns the neutral status {@code UNSUPPORTED}.
     */
    PaymentStatus fetchStatus(String providerReference);

    record PaymentGatewayRequest(
            String paymentReference,
            String orderNumber,
            BigDecimal amount,
            String currency,
            String description,
            String customerName,
            String customerEmail,
            String customerPhone,
            String shippingAddressLine,
            String idempotencyKey) {}

    record PaymentRedirect(String redirectUrl) {}

    record PaymentWebhookEvent(
            String eventType,
            String dedupKey,
            String orderNumber,
            String paymentReference,
            BigDecimal amount,
            String currency,
            String statusCode,
            String merchantId,
            String method,
            String statusMessage,
            String sanitizedPayload,
            Instant receivedAt) {}

    record RefundRequest(
            String providerReference,
            String orderNumber,
            BigDecimal amount,
            String currency,
            String reason,
            String methodDetail,
            String idempotencyKey) {}

    /**
     * @param outcome ACCEPTED, PENDING or NOT_SUPPORTED (rejections/timeouts are exceptions)
     * @param providerStatus provider's own status label (for example REFUND REQUESTED)
     */
    record RefundResult(String providerReference, String outcome, String providerStatus, String message) {}

    /**
     * @param status neutral payment status (PAID, PENDING, FAILED, CANCELLED,
     *     REFUND_PENDING, REFUNDED, CHARGEBACK) or UNSUPPORTED/UNKNOWN
     * @param providerStatus provider's own status label (for example REFUND PROCESSING)
     */
    record PaymentStatus(String status, String providerStatus, String message) {}

    /** Raised when signature verification fails; carries the parsed event for audit storage. */
    class PaymentWebhookSignatureException extends RuntimeException {
        private final PaymentWebhookEvent event;

        public PaymentWebhookSignatureException(PaymentWebhookEvent event) {
            super("Webhook signature verification failed.");
            this.event = event;
        }

        public PaymentWebhookEvent getEvent() {
            return event;
        }
    }

    /** Gateway refund/fetch failure classification (Section 9.4 and 9.6). */
    class PaymentGatewayException extends RuntimeException {
        public enum Kind {
            REJECTED,
            TIMEOUT,
            UNAVAILABLE,
            NOT_SUPPORTED
        }

        private final Kind kind;

        public PaymentGatewayException(Kind kind, String message) {
            super(message);
            this.kind = kind;
        }

        public PaymentGatewayException(Kind kind, String message, Throwable cause) {
            super(message, cause);
            this.kind = kind;
        }

        public Kind getKind() {
            return kind;
        }
    }
}
