package com.couzydrezz.inventory.api;

/** One variant/quantity line for an order stock operation. */
public record StockLine(long variantId, int quantity) {}
