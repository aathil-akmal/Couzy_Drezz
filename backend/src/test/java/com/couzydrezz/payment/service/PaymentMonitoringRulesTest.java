package com.couzydrezz.payment.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class PaymentMonitoringRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");
    private static final Instant PENDING_CUTOFF = NOW.minusSeconds(5 * 60);
    private static final Instant REFUND_CUTOFF = NOW.minusSeconds(24 * 60 * 60);

    @Test
    void pending_attempt_is_stuck_at_or_past_the_five_minute_cutoff() {
        assertThat(PaymentMonitoringRules.isStuck(
                        "PENDING", PENDING_CUTOFF.minusSeconds(1), NOW, PENDING_CUTOFF, REFUND_CUTOFF))
                .isTrue();
        assertThat(PaymentMonitoringRules.isStuck(
                        "PENDING", PENDING_CUTOFF, NOW, PENDING_CUTOFF, REFUND_CUTOFF))
                .isTrue();
        assertThat(PaymentMonitoringRules.isStuck(
                        "PENDING", PENDING_CUTOFF.plusSeconds(1), NOW, PENDING_CUTOFF, REFUND_CUTOFF))
                .isFalse();
        assertThat(PaymentMonitoringRules.isStuck(
                        "PENDING", null, NOW, PENDING_CUTOFF, REFUND_CUTOFF))
                .isFalse();
    }

    @Test
    void refund_pending_is_stuck_only_after_twenty_four_hours_since_last_update() {
        assertThat(PaymentMonitoringRules.isStuck(
                        "REFUND_PENDING", NOW.minusSeconds(3600), REFUND_CUTOFF.minusSeconds(1), PENDING_CUTOFF, REFUND_CUTOFF))
                .isTrue();
        assertThat(PaymentMonitoringRules.isStuck(
                        "REFUND_PENDING", NOW.minusSeconds(3600), REFUND_CUTOFF, PENDING_CUTOFF, REFUND_CUTOFF))
                .isTrue();
        assertThat(PaymentMonitoringRules.isStuck(
                        "REFUND_PENDING", NOW.minusSeconds(3600), REFUND_CUTOFF.plusSeconds(1), PENDING_CUTOFF, REFUND_CUTOFF))
                .isFalse();
        assertThat(PaymentMonitoringRules.isStuck(
                        "REFUND_PENDING", null, null, PENDING_CUTOFF, REFUND_CUTOFF))
                .isFalse();
    }

    @Test
    void paid_failed_cancelled_refunded_and_chargeback_attempts_are_never_stuck() {
        Instant ancient = NOW.minusSeconds(365L * 24 * 60 * 60);
        for (String status : new String[] {"PAID", "FAILED", "CANCELLED", "REFUNDED", "CHARGEBACK"}) {
            assertThat(PaymentMonitoringRules.isStuck(status, ancient, ancient, PENDING_CUTOFF, REFUND_CUTOFF))
                    .as(status)
                    .isFalse();
        }
        assertThat(PaymentMonitoringRules.isStuck(null, ancient, ancient, PENDING_CUTOFF, REFUND_CUTOFF))
                .isFalse();
    }
}
