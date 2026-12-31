package com.couzydrezz.payment.dto;

/** Simple acknowledgement for fake gateway demo controls. */
public record FakeGatewayControlResponse(String paymentReference, String outcome, String message) {}
