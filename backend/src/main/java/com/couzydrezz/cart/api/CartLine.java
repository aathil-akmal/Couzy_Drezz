package com.couzydrezz.cart.api;

/** One persisted cart line read by checkout. */
public record CartLine(long variantId, int quantity) {}
