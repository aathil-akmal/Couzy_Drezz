package com.couzydrezz.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.payment.entity.RefundEntity;
import org.junit.jupiter.api.Test;

class RefundStateMachineTest {

    private final RefundStateMachine stateMachine = new RefundStateMachine();

    @Test
    void requested_can_be_accepted_rejected_or_withdrawn() {
        assertThat(stateMachine.canTransition("REQUESTED", "PROCESSING")).isTrue();
        assertThat(stateMachine.canTransition("REQUESTED", "FAILED")).isTrue();
        assertThat(stateMachine.canTransition("REQUESTED", "CANCELLED")).isTrue();
        assertThat(stateMachine.canTransition("REQUESTED", "COMPLETED")).isFalse();
        assertThat(stateMachine.canTransition("REQUESTED", "MANUAL_PENDING")).isFalse();
    }

    @Test
    void processing_can_settle_or_fail_but_not_be_withdrawn() {
        assertThat(stateMachine.canTransition("PROCESSING", "COMPLETED")).isTrue();
        assertThat(stateMachine.canTransition("PROCESSING", "FAILED")).isTrue();
        assertThat(stateMachine.canTransition("PROCESSING", "CANCELLED")).isFalse();
        assertThat(stateMachine.canTransition("PROCESSING", "REQUESTED")).isFalse();
    }

    @Test
    void manual_pending_can_only_complete_or_cancel() {
        assertThat(stateMachine.canTransition("MANUAL_PENDING", "COMPLETED")).isTrue();
        assertThat(stateMachine.canTransition("MANUAL_PENDING", "CANCELLED")).isTrue();
        assertThat(stateMachine.canTransition("MANUAL_PENDING", "PROCESSING")).isFalse();
        assertThat(stateMachine.canTransition("MANUAL_PENDING", "FAILED")).isFalse();
    }

    @Test
    void terminal_states_are_closed_and_unknown_states_have_no_transitions() {
        for (String terminal : new String[] {"COMPLETED", "FAILED", "CANCELLED"}) {
            assertThat(stateMachine.isTerminal(terminal)).isTrue();
            for (String target : new String[] {"REQUESTED", "PROCESSING", "MANUAL_PENDING", "COMPLETED", "FAILED", "CANCELLED"}) {
                assertThat(stateMachine.canTransition(terminal, target)).isFalse();
            }
        }
        assertThat(stateMachine.isTerminal("REQUESTED")).isFalse();
        assertThat(stateMachine.isTerminal("PROCESSING")).isFalse();
        assertThat(stateMachine.isTerminal("MANUAL_PENDING")).isFalse();
        assertThat(stateMachine.canTransition("UNKNOWN", "COMPLETED")).isFalse();
    }

    @Test
    void refresh_and_cod_offline_branch_allow_direct_completion_of_manual_rows() {
        // COD offline refunds are recorded as MANUAL/COMPLETED directly by the
        // admin service (origin ADMIN, note required); the state machine still
        // treats COMPLETED as terminal afterwards.
        RefundEntity entity = new RefundEntity(
                1L,
                1L,
                "ADMIN-COD-1",
                "a".repeat(64),
                new java.math.BigDecimal("500.00"),
                "LKR",
                RefundEntity.MODE_MANUAL,
                RefundEntity.STATUS_MANUAL_PENDING,
                "Offline refund",
                null,
                RefundEntity.ORIGIN_ADMIN,
                7L,
                java.time.Instant.parse("2026-12-30T00:00:00Z"));
        entity.markCompleted(7L, "OFFLINE_COD", java.time.Instant.parse("2026-12-30T00:01:00Z"));
        assertThat(entity.getStatus()).isEqualTo(RefundEntity.STATUS_COMPLETED);
        assertThat(stateMachine.isTerminal(entity.getStatus())).isTrue();
        assertThat(stateMachine.canTransition(entity.getStatus(), RefundEntity.STATUS_REQUESTED))
                .isFalse();
    }

    @Test
    void invalid_transition_throws_conflict_with_stable_code() {
        assertThatThrownBy(() -> stateMachine.assertTransition("COMPLETED", "FAILED"))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException api = (ApiException) exception;
                    assertThat(api.getStatus().value()).isEqualTo(409);
                    assertThat(api.getCode()).isEqualTo("INVALID_STATE_TRANSITION");
                });
    }
}
