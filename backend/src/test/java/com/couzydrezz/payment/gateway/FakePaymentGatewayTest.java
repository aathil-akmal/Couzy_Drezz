package com.couzydrezz.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.couzydrezz.config.PaymentProperties;
import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.support.MutableClock;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FakePaymentGatewayTest {

    private static final Instant NOW = Instant.parse("2026-12-30T09:00:00Z");

    private FakePaymentGateway gateway;

    @BeforeEach
    void setUp() {
        PaymentProperties properties = new PaymentProperties(
                "fake", "1220000", "local-fake-notify-value", "", "", null, null, null, "http://localhost:5173");
        gateway = new FakePaymentGateway(properties, new MutableClock(NOW));
    }

    private static PaymentGateway.RefundRequest refundRequest(String reference) {
        return new PaymentGateway.RefundRequest(
                reference, "CD-20261230-ABCDEF12", new BigDecimal("1500.00"), "LKR", "Customer cancelled", "VISA", "r-key");
    }

    @Test
    void default_refund_is_accepted_and_not_yet_refunded() {
        PaymentGateway.RefundResult result = gateway.refund(refundRequest("FAKE-A"));

        assertThat(result.outcome()).isEqualTo("ACCEPTED");
        assertThat(result.providerReference()).startsWith("FAKE-RF-");
        assertThat(result.providerStatus()).isEqualTo("REFUND REQUESTED");
        PaymentGateway.PaymentStatus status = gateway.fetchStatus("FAKE-A");
        assertThat(status.status()).isEqualTo("REFUND_PENDING");
        assertThat(status.providerStatus()).isEqualTo("REFUND_REQUESTED");
    }

    @Test
    void confirmed_lifecycle_settles_immediately_and_fetch_status_reports_refunded() {
        gateway.scriptRefundOutcome("FAKE-B", "CONFIRMED");

        PaymentGateway.RefundResult result = gateway.refund(refundRequest("FAKE-B"));

        assertThat(result.outcome()).isEqualTo("ACCEPTED");
        assertThat(result.providerStatus()).isEqualTo("REFUNDED");
        assertThat(gateway.fetchStatus("FAKE-B").status()).isEqualTo("REFUNDED");
    }

    @Test
    void accepted_refund_can_be_confirmed_later_via_control() {
        gateway.refund(refundRequest("FAKE-C"));
        assertThat(gateway.fetchStatus("FAKE-C").status()).isEqualTo("REFUND_PENDING");

        gateway.confirmRefund("FAKE-C");

        assertThat(gateway.fetchStatus("FAKE-C").status()).isEqualTo("REFUNDED");
    }

    @Test
    void rejected_script_throws_rejected_and_is_consumed_once() {
        gateway.scriptRefundOutcome("FAKE-D", "REJECTED");

        assertThatThrownBy(() -> gateway.refund(refundRequest("FAKE-D")))
                .isInstanceOfSatisfying(
                        PaymentGateway.PaymentGatewayException.class,
                        exception -> assertThat(exception.getKind())
                                .isEqualTo(PaymentGateway.PaymentGatewayException.Kind.REJECTED));
        // Next attempt without a new script falls back to ACCEPTED.
        assertThat(gateway.refund(refundRequest("FAKE-D")).outcome()).isEqualTo("ACCEPTED");
    }

    @Test
    void timeout_script_throws_timeout_and_is_consumed_once() {
        gateway.scriptRefundOutcome("FAKE-E", "TIMEOUT");

        assertThatThrownBy(() -> gateway.refund(refundRequest("FAKE-E")))
                .isInstanceOfSatisfying(
                        PaymentGateway.PaymentGatewayException.class,
                        exception -> assertThat(exception.getKind())
                                .isEqualTo(PaymentGateway.PaymentGatewayException.Kind.TIMEOUT));
        assertThat(gateway.refund(refundRequest("FAKE-E")).outcome()).isEqualTo("ACCEPTED");
    }

    @Test
    void fetch_status_defaults_to_pending_and_uses_scripted_payment_status_once() {
        assertThat(gateway.fetchStatus("FAKE-UNKNOWN").status()).isEqualTo("PENDING");

        gateway.scriptPaymentStatus("FAKE-F", "PAID", "VISA", "Settled at provider");
        PaymentGateway.PaymentStatus first = gateway.fetchStatus("FAKE-F");
        assertThat(first.status()).isEqualTo("PAID");
        assertThat(first.providerStatus()).isEqualTo("RECEIVED");
        assertThat(first.message()).isEqualTo("Settled at provider");
        assertThat(gateway.fetchStatus("FAKE-F").status()).isEqualTo("PENDING");
    }

    @Test
    void scripted_failed_and_cancelled_statuses_and_pending_are_supported() {
        gateway.scriptPaymentStatus("FAKE-G", "FAILED", null, null);
        gateway.scriptPaymentStatus("FAKE-H", "CANCELLED", null, null);
        gateway.scriptPaymentStatus("FAKE-I", "PENDING", null, null);
        assertThat(gateway.fetchStatus("FAKE-G").status()).isEqualTo("FAILED");
        assertThat(gateway.fetchStatus("FAKE-H").status()).isEqualTo("CANCELLED");
        assertThat(gateway.fetchStatus("FAKE-I").status()).isEqualTo("PENDING");
        assertThatThrownBy(() -> gateway.scriptPaymentStatus("FAKE-J", "NOPE", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invalid_scripts_and_blank_references_are_rejected() {
        assertThatThrownBy(() -> gateway.scriptRefundOutcome(" ", "ACCEPTED"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> gateway.scriptRefundOutcome("FAKE-K", "BOGUS"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> gateway.confirmRefund(""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> gateway.refund(new PaymentGateway.RefundRequest(
                        "", "CD-1", new BigDecimal("1.00"), "LKR", "reason", "VISA", "k")))
                .isInstanceOfSatisfying(
                        PaymentGateway.PaymentGatewayException.class,
                        exception -> assertThat(exception.getKind())
                                .isEqualTo(PaymentGateway.PaymentGatewayException.Kind.REJECTED));
        assertThat(gateway.fetchStatus("").status()).isEqualTo("UNKNOWN");
    }

    @Test
    void reset_scripts_clears_every_in_memory_script() {
        gateway.scriptRefundOutcome("FAKE-L", "REJECTED");
        gateway.scriptPaymentStatus("FAKE-M", "PAID", null, null);
        gateway.confirmRefund("FAKE-N");

        gateway.resetScripts();

        assertThat(gateway.fetchStatus("FAKE-N").status()).isEqualTo("PENDING");
        assertThat(gateway.refund(refundRequest("FAKE-L")).outcome()).isEqualTo("ACCEPTED");
        assertThat(gateway.fetchStatus("FAKE-M").status()).isEqualTo("PENDING");
    }
}
