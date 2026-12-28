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

    List<OrderMovementView> findMovementsForOrder(long orderId);
}
