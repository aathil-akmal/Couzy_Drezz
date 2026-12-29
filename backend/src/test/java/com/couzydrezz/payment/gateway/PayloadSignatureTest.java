package com.couzydrezz.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.couzydrezz.config.PaymentProperties;
import com.couzydrezz.payment.api.PaymentGateway;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PayHereSignatureTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-27T10:00:00Z"), ZoneOffset.UTC);
    private static final String MERCHANT_ID = "1220000";
    private static final String TEST_VALUE = "unit-test-value";
    private static final String ORDER_NUMBER = "CD-20261227-ABCDEFGH";

    private static PaymentProperties properties() {
        return new PaymentProperties(
                "fake", MERCHANT_ID, TEST_VALUE, "", "", "", "", "", "http://localhost:5173");
    }

    private final FakePaymentGateway gateway = new FakePaymentGateway(properties(), CLOCK);

    @Test
    void signature_matches_payhere_md5_algorithm() {
        String signatureHash = PayHereSignature.md5HexUpper(TEST_VALUE);
        String expected = PayHereSignature.md5HexUpper(
                MERCHANT_ID + ORDER_NUMBER + "3500.00" + "LKR" + "2" + signatureHash);
        String actual = PayHereSignature.notifySignature(
                MERCHANT_ID, TEST_VALUE, ORDER_NUMBER, "3500.00", "LKR", "2");
        assertThat(actual).isEqualTo(expected).hasSize(32);
    }

    @Test
    void valid_signed_form_body_is_parsed_with_verified_digest() {
        String body = gateway.signedNotificationBody(
                ORDER_NUMBER, "FAKE-ABC", new BigDecimal("3500.00"), "LKR", "2", "VISA", "Payment successful");
        PaymentGateway.PaymentWebhookEvent event =
                gateway.verifyAndParseWebhook(body, "application/x-www-form-urlencoded", Map.of());
        assertThat(event.eventType()).isEqualTo("PAYMENT_SUCCESS");
        assertThat(event.orderNumber()).isEqualTo(ORDER_NUMBER);
        assertThat(event.paymentReference()).isEqualTo("FAKE-ABC");
        assertThat(event.amount()).isEqualByComparingTo("3500.00");
        assertThat(event.currency()).isEqualTo("LKR");
        assertThat(event.statusCode()).isEqualTo("2");
        assertThat(event.merchantId()).isEqualTo(MERCHANT_ID);
        assertThat(event.dedupKey()).hasSize(64);
        assertThat(event.sanitizedPayload()).doesNotContain("md5sig").doesNotContain(TEST_VALUE);
    }

    @Test
    void dedup_digest_is_stable_and_ignores_field_order() {
        String first = "merchant_id=1220000&order_id=CD-1&payment_id=FAKE-1&payhere_amount=3500.00"
                + "&payhere_currency=LKR&status_code=2&md5sig=ABC";
        String second = "status_code=2&payhere_currency=LKR&order_id=CD-1&merchant_id=1220000"
                + "&payment_id=FAKE-1&magic=ignored&md5sig=ABC&payhere_amount=3500.00";
        String sig = PayHereSignature.notifySignature(MERCHANT_ID, TEST_VALUE, "CD-1", "3500.00", "LKR", "2");
        first = first.replace("md5sig=ABC", "md5sig=" + sig);
        second = second.replace("md5sig=ABC", "md5sig=" + sig);
        PaymentGateway.PaymentWebhookEvent firstEvent =
                gateway.verifyAndParseWebhook(first, "application/x-www-form-urlencoded", Map.of());
        PaymentGateway.PaymentWebhookEvent secondEvent =
                gateway.verifyAndParseWebhook(second, "application/x-www-form-urlencoded", Map.of());
        assertThat(firstEvent.dedupKey()).isEqualTo(secondEvent.dedupKey());
        assertThat(firstEvent.dedupKey()).isEqualTo(PayHereSignature.dedupDigest(
                MERCHANT_ID, "CD-1", "FAKE-1", "2", "3500.00", "LKR"));
    }

    @Test
    void tampered_amount_or_signature_is_rejected_and_event_is_preserved() {
        String body = gateway.signedNotificationBody(
                ORDER_NUMBER, "FAKE-ABC", new BigDecimal("3500.00"), "LKR", "2", "VISA", "ok");
        String tampered = body.replace("payhere_amount=3500.00", "payhere_amount=1.00");
        assertThatThrownBy(() -> gateway.verifyAndParseWebhook(
                        tampered, "application/x-www-form-urlencoded", Map.of()))
                .isInstanceOfSatisfying(PaymentGateway.PaymentWebhookSignatureException.class, exception -> {
                    assertThat(exception.getEvent().orderNumber()).isEqualTo(ORDER_NUMBER);
                    assertThat(exception.getEvent().amount()).isEqualByComparingTo("1.00");
                });
        String encoded = "merchant_id=1220000&order_id=CD-1&md5sig="
                + URLEncoder.encode("deadbeef", StandardCharsets.UTF_8);
        assertThatThrownBy(() -> gateway.verifyAndParseWebhook(encoded, "application/x-www-form-urlencoded", Map.of()))
                .isInstanceOf(PaymentGateway.PaymentWebhookSignatureException.class);
    }

    @Test
    void fake_redirect_uses_web_base_url_and_encodes_parameters() {
        PaymentGateway.PaymentRedirect redirect = gateway.createPayment(new PaymentGateway.PaymentGatewayRequest(
                "FAKE-XYZ", ORDER_NUMBER, new BigDecimal("3500.00"), "LKR",
                "desc", "Name", "a@example.com", "+94770000000", "addr", "ORDER-1"));
        assertThat(redirect.redirectUrl())
                .isEqualTo("http://localhost:5173/fake-gateway?order=CD-20261227-ABCDEFGH&payment=FAKE-XYZ");
        assertThat(gateway.newPaymentReference()).startsWith("FAKE-").doesNotEndWith("-");
    }
}
