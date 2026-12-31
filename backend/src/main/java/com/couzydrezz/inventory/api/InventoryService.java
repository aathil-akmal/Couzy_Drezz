package com.couzydrezz.inventory.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Published inventory operations used by other modules (Section 3, Section 6.3).
 * Catalog creates the inventory row through this port; it never touches the
 * inventory tables directly.
 */
public interface InventoryService {

    InventorySnapshot createForVariant(long variantId, int initialStock, Long actorUserId, String reason);

    InventorySnapshot findByVariantId(long variantId);

    Map<Long, InventorySnapshot> findSnapshots(Collection<Long> variantIds);

    boolean hasMovements(long variantId);

    boolean hasMovementsForVariants(Collection<Long> variantIds);

    /**
     * Atomically reserves stock for every line using one conditional UPDATE per
     * variant and appends RESERVATION movements in the caller's transaction.
     * Repeating the same order reservation is a no-op.
     */
    StockReservationOutcome reserveForOrder(long orderId, List<StockLine> lines, String reason);

    /**
     * Atomically releases stock previously reserved for an order, appending
     * RELEASE movements. Repeating the same release changes nothing.
     */
    StockReservationOutcome releaseForOrder(long orderId, List<StockLine> lines, String reason);

    /**
     * Converts the order's active reservations into SALE movements (ship step,
     * Sections 9.7 and 10.6). Idempotent per line; fails when a reservation was
     * already released or no longer covers the quantity.
     */
    StockReservationOutcome convertReservationToSale(long orderId, List<StockLine> lines, Long actorUserId, String reason);

    /**
     * Puts shipped goods back on hand with RETURN movements (refused COD parcel
     * at the door). Idempotent per line.
     */
    StockReservationOutcome returnForOrder(long orderId, List<StockLine> lines, Long actorUserId, String reason);

    /** True when every line of the order still has an active (unreleased, unsold) reservation. */
    boolean hasActiveReservationForOrder(long orderId, List<StockLine> lines);

    List<OrderMovementView> findMovementsForOrder(long orderId);
}
