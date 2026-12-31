package com.couzydrezz.payment.dto;

import com.couzydrezz.payment.api.PaymentSummaryResponse;
import com.couzydrezz.payment.api.RefundSummaryResponse;
import java.util.List;

/** Admin refund detail: refund, payment, linked order and confirmation history (Section 7.15). */
public record AdminRefundDetailResponse(
        RefundSummaryResponse refund,
        PaymentSummaryResponse payment,
        AdminOrderSnapshotResponse order,
        List<AdminRefundAuditResponse> history) {

    public AdminRefundDetailResponse {
        history = history == null ? List.of() : List.copyOf(history);
    }
}
