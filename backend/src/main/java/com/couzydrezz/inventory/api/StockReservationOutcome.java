package com.couzydrezz.inventory.api;

/** Result of an atomic reservation or release attempt for an order. */
public record StockReservationOutcome(boolean success, Long failedVariantId, int availableQuantity) {

    public static StockReservationOutcome ok() {
        return new StockReservationOutcome(true, null, 0);
    }

    public static StockReservationOutcome insufficientStock(long variantId, int availableQuantity) {
        return new StockReservationOutcome(false, variantId, Math.max(availableQuantity, 0));
    }
}
