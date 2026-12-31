package com.couzydrezz.payment.dto;

import jakarta.validation.constraints.Size;

/** Optional note body for refund confirm/cancel. */
public record RefundNoteRequest(@Size(max = 500, message = "Note must be at most 500 characters.") String note) {}
