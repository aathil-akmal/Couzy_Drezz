package com.couzydrezz.payment.service;

import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.payment.entity.PaymentEntity;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Payment attempt state machine (Sections 6.6 and 9.2). */
@Service
public class PaymentStateMachine {

    private static final Map<String, Set<String>> ALLOWED = Map.of(
            PaymentEntity.STATUS_PENDING,
            Set.of(PaymentEntity.STATUS_PAID, PaymentEntity.STATUS_FAILED, PaymentEntity.STATUS_CANCELLED),
            PaymentEntity.STATUS_PAID,
            Set.of(PaymentEntity.STATUS_REFUND_PENDING, PaymentEntity.STATUS_REFUNDED, PaymentEntity.STATUS_CHARGEBACK),
            PaymentEntity.STATUS_FAILED,
            Set.of(),
            PaymentEntity.STATUS_CANCELLED,
            Set.of(),
            PaymentEntity.STATUS_REFUND_PENDING,
            Set.of(PaymentEntity.STATUS_REFUNDED, PaymentEntity.STATUS_PAID),
            PaymentEntity.STATUS_REFUNDED,
            Set.of(),
            PaymentEntity.STATUS_CHARGEBACK,
            Set.of());

    public boolean canTransition(String from, String to) {
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    public boolean isTerminal(String status) {
        return PaymentEntity.STATUS_FAILED.equals(status)
                || PaymentEntity.STATUS_CANCELLED.equals(status)
                || PaymentEntity.STATUS_REFUNDED.equals(status)
                || PaymentEntity.STATUS_CHARGEBACK.equals(status);
    }

    public void assertTransition(String from, String to) {
        if (!canTransition(from, to)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATE_TRANSITION",
                    "Invalid state transition",
                    "Payment cannot move from " + from + " to " + to + ".");
        }
    }
}
