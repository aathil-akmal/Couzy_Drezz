package com.couzydrezz.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.couzydrezz.common.exception.ApiException;
import org.junit.jupiter.api.Test;

class PaymentStateMachineTest {

    private final PaymentStateMachine stateMachine = new PaymentStateMachine();

    @Test
    void pending_can_only_move_to_paid_failed_or_cancelled() {
        assertThat(stateMachine.canTransition("PENDING", "PAID")).isTrue();
        assertThat(stateMachine.canTransition("PENDING", "FAILED")).isTrue();
        assertThat(stateMachine.canTransition("PENDING", "CANCELLED")).isTrue();
        assertThat(stateMachine.canTransition("PENDING", "REFUNDED")).isFalse();
        assertThat(stateMachine.canTransition("PENDING", "CHARGEBACK")).isFalse();
    }

    @Test
    void paid_can_refund_or_chargeback_and_terminals_are_closed() {
        assertThat(stateMachine.canTransition("PAID", "REFUND_PENDING")).isTrue();
        assertThat(stateMachine.canTransition("PAID", "REFUNDED")).isTrue();
        assertThat(stateMachine.canTransition("PAID", "CHARGEBACK")).isTrue();
        assertThat(stateMachine.canTransition("REFUND_PENDING", "REFUNDED")).isTrue();
        assertThat(stateMachine.canTransition("REFUND_PENDING", "PAID")).isTrue();
        assertThat(stateMachine.canTransition("REFUND_PENDING", "REFUND_PENDING")).isFalse();
        assertThat(stateMachine.canTransition("REFUND_PENDING", "CHARGEBACK")).isFalse();
        assertThat(stateMachine.canTransition("REFUND_PENDING", "CANCELLED")).isFalse();
        assertThat(stateMachine.canTransition("PAID", "PAID")).isFalse();
        assertThat(stateMachine.canTransition("PAID", "REFUND_PENDING")).isTrue();
        assertThat(stateMachine.canTransition("REFUNDED", "PAID")).isFalse();
        assertThat(stateMachine.canTransition("CHARGEBACK", "REFUNDED")).isFalse();
        assertThat(stateMachine.canTransition("CANCELLED", "PAID")).isFalse();
        assertThat(stateMachine.canTransition("FAILED", "PENDING")).isFalse();
        assertThat(stateMachine.canTransition("UNKNOWN", "PAID")).isFalse();
        assertThat(stateMachine.isTerminal("REFUND_PENDING")).isFalse();
        assertThat(stateMachine.isTerminal("PENDING")).isFalse();
        assertThat(stateMachine.isTerminal("FAILED")).isTrue();
        assertThat(stateMachine.isTerminal("CANCELLED")).isTrue();
        assertThat(stateMachine.isTerminal("PAID")).isFalse();
        assertThat(stateMachine.isTerminal("REFUNDED")).isTrue();
        assertThat(stateMachine.isTerminal("CHARGEBACK")).isTrue();
    }

    @Test
    void invalid_transition_throws_conflict() {
        assertThatThrownBy(() -> stateMachine.assertTransition("CANCELLED", "PAID"))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getCode())
                        .isEqualTo("INVALID_STATE_TRANSITION"));
    }
}
