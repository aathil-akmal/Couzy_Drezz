package com.couzydrezz.payment.dto;

/** Fast 200 acknowledgement returned to gateways for processed or duplicate notifications. */
public record WebhookAckResponse(String status) {}
