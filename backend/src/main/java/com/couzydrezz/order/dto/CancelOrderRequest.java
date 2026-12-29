package com.couzydrezz.order.dto;

import jakarta.validation.constraints.Size;

/** Optional body for POST /account/orders/{orderNumber}/cancel. */
public record CancelOrderRequest(@Size(max = 500, message = "Reason must be at most 500 characters.") String reason) {}
