package com.couzydrezz.inventory.api;

import java.util.Collection;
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
}
