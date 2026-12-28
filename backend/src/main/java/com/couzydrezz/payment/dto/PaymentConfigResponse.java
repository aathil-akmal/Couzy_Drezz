package com.couzydrezz.payment.dto;

/** Public payment capability flags used by the SPA to gate the fake gateway route. */
public record PaymentConfigResponse(boolean fakeGatewayEnabled) {}
