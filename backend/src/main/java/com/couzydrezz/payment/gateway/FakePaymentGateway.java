package com.couzydrezz.payment.gateway;

import com.couzydrezz.config.PaymentProperties;
import com.couzydrezz.payment.api.PaymentGateway;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import tools.jackson.databind.json.JsonMapper;

/**
 * Phase 3/4A fake gateway adapter (Section 9.10). Mirrors PayHere's notify
 * field names, md5sig formula, status codes and synthesised dedup digest so the
 * real webhook path is exercised locally and in tests. It makes no network
 * call. Phase 4A adds a scriptable in-memory refund/status lifecycle used by
 * tests and the admin fake-gateway demo controls.
 */
public class FakePaymentGateway implements PaymentGateway {

    public static final String PROVIDER_KEY = "FAKE";

    public static final String REFUND_ACCEPTED = "ACCEPTED";
    public static final String REFUND_CONFIRMED = "CONFIRMED";
    public static final String REFUND_REJECTED = "REJECTED";
    public static final String REFUND_TIMEOUT = "TIMEOUT";

    public static final String STATUS_PAID = "PAID";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_CANCELLED = "CANCELLED";
    public static final String STATUS_PENDING = "PENDING";

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final PaymentProperties properties;
    private final Clock clock;

    private final Map<String, String> nextRefundOutcome = new ConcurrentHashMap<>();
    private final Map<String, String> refundProviderStatus = new ConcurrentHashMap<>();
    private final Map<String, PaymentStatus> nextPaymentStatus = new ConcurrentHashMap<>();

    public FakePaymentGateway(PaymentProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public String providerKey() {
        return PROVIDER_KEY;
    }

    @Override
    public String expectedMerchantId() {
        return properties.fakeMerchantId();
    }

    @Override
    public String newPaymentReference() {
        return "FAKE-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
    }

    @Override
    public PaymentRedirect createPayment(PaymentGatewayRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Payment request is required.");
        }
        String redirect = properties.webBaseUrl()
                + "/fake-gateway?order="
                + URLEncoder.encode(request.orderNumber(), StandardCharsets.UTF_8)
                + "&payment="
                + URLEncoder.encode(request.paymentReference(), StandardCharsets.UTF_8);
        return new PaymentRedirect(redirect);
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        if (request == null || request.providerReference() == null || request.providerReference().isBlank()) {
            throw new PaymentGatewayException(
                    PaymentGatewayException.Kind.REJECTED, "Payment reference is required for a refund.");
        }
        String paymentReference = request.providerReference();
        String scripted = nextRefundOutcome.remove(paymentReference);
        String outcome = scripted == null ? REFUND_ACCEPTED : scripted;
        switch (outcome) {
            case REFUND_REJECTED -> throw new PaymentGatewayException(
                    PaymentGatewayException.Kind.REJECTED, "Refund rejected by fake gateway.");
            case REFUND_TIMEOUT -> throw new PaymentGatewayException(
                    PaymentGatewayException.Kind.TIMEOUT, "Refund request timed out at fake gateway.");
            default -> {
                String providerRefundReference =
                        "FAKE-RF-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
                boolean confirmed = REFUND_CONFIRMED.equals(outcome);
                refundProviderStatus.put(paymentReference, confirmed ? "REFUNDED" : "REFUND_REQUESTED");
                return new RefundResult(
                        providerRefundReference,
                        "ACCEPTED",
                        confirmed ? "REFUNDED" : "REFUND REQUESTED",
                        confirmed ? "Refund accepted and settled by fake gateway." : "Refund accepted by fake gateway.");
            }
        }
    }

    @Override
    public PaymentStatus fetchStatus(String providerReference) {
        if (providerReference == null || providerReference.isBlank()) {
            return new PaymentStatus("UNKNOWN", "UNKNOWN", "No payment reference supplied.");
        }
        String refundStatus = refundProviderStatus.get(providerReference);
        if (refundStatus != null) {
            if ("REFUNDED".equals(refundStatus)) {
                return new PaymentStatus("REFUNDED", "REFUNDED", "Refund completed.");
            }
            return new PaymentStatus("REFUND_PENDING", refundStatus, "Refund is still being processed.");
        }
        PaymentStatus scripted = nextPaymentStatus.remove(providerReference);
        if (scripted != null) {
            return scripted;
        }
        return new PaymentStatus("PENDING", "PENDING", "No authoritative update is available yet.");
    }

    /** Test/demo control: script the next refund call for a payment reference. */
    public void scriptRefundOutcome(String paymentReference, String outcome) {
        if (paymentReference == null || paymentReference.isBlank()) {
            throw new IllegalArgumentException("Payment reference is required.");
        }
        String normalized = outcome == null ? "" : outcome.trim().toUpperCase(Locale.ROOT);
        switch (normalized) {
            case REFUND_ACCEPTED, REFUND_CONFIRMED, REFUND_REJECTED, REFUND_TIMEOUT ->
                nextRefundOutcome.put(paymentReference, normalized);
            default -> throw new IllegalArgumentException("Unsupported fake refund outcome: " + outcome);
        }
    }

    /** Test/demo control: mark an accepted fake refund as confirmed at the provider. */
    public void confirmRefund(String paymentReference) {
        if (paymentReference == null || paymentReference.isBlank()) {
            throw new IllegalArgumentException("Payment reference is required.");
        }
        refundProviderStatus.put(paymentReference, "REFUNDED");
    }

    /** Test/demo control: script the next fetchStatus response for a payment reference. */
    public void scriptPaymentStatus(String paymentReference, String outcome, String method, String message) {
        if (paymentReference == null || paymentReference.isBlank()) {
            throw new IllegalArgumentException("Payment reference is required.");
        }
        String normalized = outcome == null ? "" : outcome.trim().toUpperCase(Locale.ROOT);
        PaymentStatus status = switch (normalized) {
            case STATUS_PAID ->
                new PaymentStatus("PAID", "RECEIVED", message == null ? "Payment received." : message);
            case STATUS_FAILED ->
                new PaymentStatus("FAILED", "FAILED", message == null ? "Payment failed." : message);
            case STATUS_CANCELLED ->
                new PaymentStatus("CANCELLED", "CANCELLED", message == null ? "Payment cancelled." : message);
            case STATUS_PENDING ->
                new PaymentStatus("PENDING", "PENDING", message == null ? "Payment still pending." : message);
            default -> throw new IllegalArgumentException("Unsupported fake payment status: " + outcome);
        };
        nextPaymentStatus.put(paymentReference, status);
    }

    public void resetScripts() {
        nextRefundOutcome.clear();
        refundProviderStatus.clear();
        nextPaymentStatus.clear();
    }

    @Override
    public PaymentWebhookEvent verifyAndParseWebhook(
            String rawBody, String contentType, Map<String, String> headers) {
        Map<String, String> fields = parseFields(rawBody);
        String merchantId = fields.get("merchant_id");
        String orderId = fields.get("order_id");
        String paymentId = fields.get("payment_id");
        String amountRaw = fields.get("payhere_amount");
        String currency = fields.get("payhere_currency");
        String statusCode = fields.get("status_code");
        String statusMessage = fields.get("status_message");
        String method = fields.get("method");
        String postedSignature = fields.get("md5sig");
        Instant receivedAt = clock.instant();

        String dedupKey = PayHereSignature.dedupDigest(
                merchantId, orderId, paymentId, statusCode, amountRaw, currency);
        String eventType = eventTypeFor(statusCode);
        String sanitizedPayload = sanitizedPayload(fields);

        BigDecimal amount = null;
        if (amountRaw != null && !amountRaw.isBlank()) {
            try {
                amount = new BigDecimal(amountRaw.trim());
            } catch (NumberFormatException ignored) {
                amount = null;
            }
        }

        PaymentWebhookEvent event = new PaymentWebhookEvent(
                eventType,
                dedupKey,
                orderId,
                paymentId,
                amount,
                currency,
                statusCode,
                merchantId,
                method,
                statusMessage,
                sanitizedPayload,
                receivedAt);

        String expected = PayHereSignature.notifySignature(
                merchantId, properties.fakeMerchantSecret(), orderId, amountRaw, currency, statusCode);
        boolean signatureValid = postedSignature != null
                && !postedSignature.isBlank()
                && MessageDigest.isEqual(
                        expected.getBytes(StandardCharsets.UTF_8),
                        postedSignature.trim().toUpperCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
        if (!signatureValid) {
            throw new PaymentWebhookSignatureException(event);
        }
        return event;
    }

    /** Builds the form-encoded, correctly signed payload the local simulator posts. */
    public String signedNotificationBody(
            String orderNumber,
            String paymentReference,
            BigDecimal amount,
            String currency,
            String statusCode,
            String method,
            String statusMessage) {
        String amountText = amount == null ? "" : amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        String merchantId = expectedMerchantId();
        String signature = PayHereSignature.notifySignature(
                merchantId, properties.fakeMerchantSecret(), orderNumber, amountText, currency, statusCode);
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("merchant_id", merchantId);
        fields.put("order_id", orderNumber);
        fields.put("payment_id", paymentReference);
        fields.put("payhere_amount", amountText);
        fields.put("payhere_currency", currency);
        fields.put("status_code", statusCode);
        fields.put("md5sig", signature);
        fields.put("method", method == null ? "VISA" : method);
        fields.put("status_message", statusMessage == null ? "" : statusMessage);
        StringBuilder form = new StringBuilder();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (form.length() > 0) {
                form.append('&');
            }
            form.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue() == null ? "" : entry.getValue(), StandardCharsets.UTF_8));
        }
        return form.toString();
    }

    private static Map<String, String> parseFields(String rawBody) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (rawBody == null || rawBody.isBlank()) {
            return fields;
        }
        for (String pair : rawBody.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int separator = pair.indexOf('=');
            String key = separator < 0 ? pair : pair.substring(0, separator);
            String value = separator < 0 ? "" : pair.substring(separator + 1);
            fields.put(urlDecode(key), urlDecode(value));
        }
        return fields;
    }

    private static String urlDecode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            return value;
        }
    }

    private static String eventTypeFor(String statusCode) {
        if (statusCode == null) {
            return "PAYMENT_NOTIFICATION";
        }
        return switch (statusCode.trim()) {
            case "2" -> "PAYMENT_SUCCESS";
            case "0" -> "PAYMENT_PENDING";
            case "-1" -> "PAYMENT_CANCELLED";
            case "-2" -> "PAYMENT_FAILED";
            case "-3" -> "PAYMENT_CHARGEBACK";
            default -> "PAYMENT_NOTIFICATION";
        };
    }

    private static String sanitizedPayload(Map<String, String> fields) {
        Map<String, String> safe = new LinkedHashMap<>();
        for (String key : new String[] {
            "merchant_id",
            "order_id",
            "payment_id",
            "payhere_amount",
            "payhere_currency",
            "status_code",
            "method",
            "status_message"
        }) {
            if (fields.containsKey(key)) {
                safe.put(key, fields.get(key));
            }
        }
        return MAPPER.writeValueAsString(safe);
    }
}
