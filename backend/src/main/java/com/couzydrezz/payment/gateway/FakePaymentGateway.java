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
import tools.jackson.databind.json.JsonMapper;

/**
 * Phase 3 fake gateway adapter (Section 9.10). Mirrors PayHere's notify field
 * names, md5sig formula, status codes and synthesised dedup digest so the real
 * webhook path is exercised locally and in tests. It makes no network call.
 */
public class FakePaymentGateway implements PaymentGateway {

    public static final String PROVIDER_KEY = "FAKE";

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final PaymentProperties properties;
    private final Clock clock;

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
