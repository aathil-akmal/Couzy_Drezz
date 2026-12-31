package com.couzydrezz.order.dto;

/** Body for POST /api/v1/admin/orders/{orderNumber}/deliver (Section 7.14). */
public record DeliverOrderRequest(Boolean codCollected) {}
