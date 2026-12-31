package com.couzydrezz.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.couzydrezz.common.exception.ApiException;
import org.junit.jupiter.api.Test;

class OrderStateMachineTest {

    private final OrderStateMachine stateMachine = new OrderStateMachine();

    @Test
    void allows_only_the_documented_order_transitions() {
        assertThat(stateMachine.canTransition("AWAITING_PAYMENT", "PROCESSING")).isTrue();
        assertThat(stateMachine.canTransition("AWAITING_PAYMENT", "CANCELLED")).isTrue();
        assertThat(stateMachine.canTransition("PROCESSING", "SHIPPED")).isTrue();
        assertThat(stateMachine.canTransition("PROCESSING", "CANCELLED")).isTrue();
        assertThat(stateMachine.canTransition("SHIPPED", "DELIVERED")).isTrue();

        assertThat(stateMachine.canTransition("AWAITING_PAYMENT", "SHIPPED")).isFalse();
        assertThat(stateMachine.canTransition("AWAITING_PAYMENT", "DELIVERED")).isFalse();
        assertThat(stateMachine.canTransition("PROCESSING", "DELIVERED")).isFalse();
        assertThat(stateMachine.canTransition("SHIPPED", "CANCELLED")).isFalse();
        assertThat(stateMachine.canTransition("DELIVERED", "CANCELLED")).isFalse();
        assertThat(stateMachine.canTransition("CANCELLED", "PROCESSING")).isFalse();
        assertThat(stateMachine.canTransition("PROCESSING", "DELIVERED")).isFalse();
        assertThat(stateMachine.canTransition("SHIPPED", "PROCESSING")).isFalse();
        assertThat(stateMachine.canTransition("DELIVERED", "SHIPPED")).isFalse();
        assertThat(stateMachine.canTransition("DELIVERED", "CANCELLED")).isFalse();
        assertThat(stateMachine.canTransition("CANCELLED", "CANCELLED")).isFalse();
    }

    @Test
    void open_cod_status_covers_every_non_terminal_order_state() {
        assertThat(OrderStateMachine.isOpenCodStatus("AWAITING_PAYMENT")).isTrue();
        assertThat(OrderStateMachine.isOpenCodStatus("PROCESSING")).isTrue();
        assertThat(OrderStateMachine.isOpenCodStatus("SHIPPED")).isTrue();
        assertThat(OrderStateMachine.isOpenCodStatus("DELIVERED")).isFalse();
        assertThat(OrderStateMachine.isOpenCodStatus("CANCELLED")).isFalse();
    }

    @Test
    void ship_and_deliver_transitions_are_accepted_but_shipped_cannot_cancel() {
        stateMachine.assertTransition("PROCESSING", "SHIPPED");
        stateMachine.assertTransition("SHIPPED", "DELIVERED");
        assertThatThrownBy(() -> stateMachine.assertTransition("SHIPPED", "CANCELLED"))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getCode())
                        .isEqualTo("INVALID_STATE_TRANSITION"));
    }

    @Test
    void invalid_transition_throws_conflict_with_stable_code() {
        assertThatThrownBy(() -> stateMachine.assertTransition("DELIVERED", "CANCELLED"))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException api = (ApiException) exception;
                    assertThat(api.getStatus().value()).isEqualTo(409);
                    assertThat(api.getCode()).isEqualTo("INVALID_STATE_TRANSITION");
                });
    }
}
