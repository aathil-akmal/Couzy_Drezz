package com.couzydrezz.payment.api;

import java.time.Instant;

/** Applies a retrieval status to a PENDING or CHARGEBACK-eligible attempt (Section 9.5). */
public interface PaymentSweepPort {

    PaymentSweepOutcome applyRetrievedStatus(long paymentId, PaymentGateway.PaymentStatus status, Instant now);
}
