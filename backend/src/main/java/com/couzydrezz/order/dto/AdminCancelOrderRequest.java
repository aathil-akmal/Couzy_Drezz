package com.couzydrezz.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body for POST /api/v1/admin/orders/{orderNumber}/cancel (Section 7.14).
 * {@code refusedCod} must be true to record the Section 9.7 exception: a
 * cash-on-delivery parcel that was already SHIPPED and refused at the door.
 * Normal concurrent ship/cancel requests omit it, so exactly one of the two
 * actions can win.
 */
public record AdminCancelOrderRequest(
        @NotBlank(message = "Reason is required.") @Size(max = 500, message = "Reason must be at most 500 characters.")
                String reason,
        Boolean refusedCod) {

    public AdminCancelOrderRequest(String reason) {
        this(reason, null);
    }
}
