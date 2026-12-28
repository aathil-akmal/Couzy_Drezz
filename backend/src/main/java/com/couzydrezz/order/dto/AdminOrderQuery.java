package com.couzydrezz.order.dto;

import java.time.Instant;

/** Parsed admin order queue filters. */
public record AdminOrderQuery(
        String status,
        String paymentMethod,
        Instant from,
        Instant to,
        String q,
        String sort,
        int page,
        int pageSize) {}
