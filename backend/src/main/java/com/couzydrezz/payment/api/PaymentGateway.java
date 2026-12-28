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
}
