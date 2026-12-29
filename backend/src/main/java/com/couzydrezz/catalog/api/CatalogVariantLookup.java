package com.couzydrezz.catalog.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Published read-only lookup used by the inventory module to show variant and
 * product summaries without depending on catalog internals.
 */
public interface CatalogVariantLookup {

    /** Variant IDs whose SKU or product name contains the query (case-insensitive). */
    List<Long> findVariantIdsMatching(String query);

    Map<Long, VariantSummary> findVariantSummaries(Collection<Long> variantIds);

    /** Detailed pricing, labels, image and active flags for cart and checkout. */
    Map<Long, VariantDetail> findVariantDetails(Collection<Long> variantIds);
}
