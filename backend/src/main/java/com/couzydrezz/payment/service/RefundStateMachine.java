package com.couzydrezz.payment.service;

import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.payment.entity.RefundEntity;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Refund state machine (Sections 7.15 and 9.6). */
@Service
public class RefundStateMachine {

    private static final Map<String, Set<String>> ALLOWED = Map.of(
            RefundEntity.STATUS_REQUESTED,
            Set.of(RefundEntity.STATUS_PROCESSING, RefundEntity.STATUS_FAILED, RefundEntity.STATUS_CANCELLED),
            RefundEntity.STATUS_PROCESSING,
            Set.of(RefundEntity.STATUS_COMPLETED, RefundEntity.STATUS_FAILED),
            RefundEntity.STATUS_MANUAL_PENDING,
            Set.of(RefundEntity.STATUS_COMPLETED, RefundEntity.STATUS_CANCELLED),
            RefundEntity.STATUS_COMPLETED,
            Set.of(),
            RefundEntity.STATUS_FAILED,
            Set.of(),
            RefundEntity.STATUS_CANCELLED,
            Set.of());

    public boolean canTransition(String from, String to) {
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    public boolean isTerminal(String status) {
        return RefundEntity.STATUS_COMPLETED.equals(status)
                || RefundEntity.STATUS_FAILED.equals(status)
                || RefundEntity.STATUS_CANCELLED.equals(status);
    }

    public void assertTransition(String from, String to) {
        if (!canTransition(from, to)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATE_TRANSITION",
                    "Invalid state transition",
                    "Refund cannot move from " + from + " to " + to + ".");
        }
    }
}
