package com.couzydrezz.payment.dto;

/** Result of a local fake-gateway notification simulation. */
public record FakeGatewaySimulationResponse(String orderNumber, String outcome, String orderStatus) {}
