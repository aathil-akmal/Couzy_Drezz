package com.couzydrezz.order.dto;

import com.couzydrezz.user.api.AccountSummary;

/** Safe customer summary for admin order detail (never includes credentials). */
public record CustomerSummaryResponse(long userId, String email, String firstName, String lastName, String phone) {

    public static CustomerSummaryResponse from(AccountSummary summary) {
        if (summary == null) {
            return new CustomerSummaryResponse(0L, "", "", "", null);
        }
        return new CustomerSummaryResponse(
                summary.userId(),
                summary.email(),
                summary.firstName(),
                summary.lastName(),
                summary.phone());
    }
}
