package com.couzydrezz.inventory.repository;

import com.couzydrezz.inventory.entity.InventoryEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryRepository extends JpaRepository<InventoryEntity, Long> {

    Optional<InventoryEntity> findByVariantId(Long variantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryEntity i where i.variantId = :variantId")
    Optional<InventoryEntity> findByVariantIdForUpdate(@Param("variantId") Long variantId);

    List<InventoryEntity> findByVariantIdIn(Collection<Long> variantIds);

    @Query("select i from InventoryEntity i "
            + "where (:lowStockOnly = false or (i.quantityOnHand - i.quantityReserved) <= i.lowStockThreshold) "
            + "and (:filterByVariants = false or i.variantId in :variantIds)")
    Page<InventoryEntity> search(
            @Param("lowStockOnly") boolean lowStockOnly,
            @Param("filterByVariants") boolean filterByVariants,
            @Param("variantIds") Collection<Long> variantIds,
            Pageable pageable);

    /**
     * Single conditional UPDATE re-checking available stock in the database so
     * two concurrent reservations of the last unit cannot both succeed.
     */
    @Modifying(flushAutomatically = true)
    @Query("update InventoryEntity i "
            + "set i.quantityReserved = i.quantityReserved + :quantity, "
            + "i.version = i.version + 1, i.updatedAt = :now "
            + "where i.variantId = :variantId "
            + "and (i.quantityOnHand - i.quantityReserved) >= :quantity")
    int reserve(@Param("variantId") Long variantId, @Param("quantity") int quantity, @Param("now") Instant now);

    /** Single conditional UPDATE releasing a previously reserved quantity. */
    @Modifying(flushAutomatically = true)
    @Query("update InventoryEntity i "
            + "set i.quantityReserved = i.quantityReserved - :quantity, "
            + "i.version = i.version + 1, i.updatedAt = :now "
            + "where i.variantId = :variantId AND i.quantityReserved >= :quantity")
    int release(@Param("variantId") Long variantId, @Param("quantity") int quantity, @Param("now") Instant now);

    /**
     * Single conditional UPDATE converting a reservation into a sale: both the
     * reserved and on-hand quantities drop by the shipped quantity in one
     * statement so two concurrent ship requests cannot double-consume stock.
     */
    @Modifying(flushAutomatically = true)
    @Query("update InventoryEntity i "
            + "set i.quantityOnHand = i.quantityOnHand - :quantity, "
            + "i.quantityReserved = i.quantityReserved - :quantity, "
            + "i.version = i.version + 1, i.updatedAt = :now "
            + "where i.variantId = :variantId "
            + "AND i.quantityReserved >= :quantity AND i.quantityOnHand >= :quantity")
    int sell(@Param("variantId") Long variantId, @Param("quantity") int quantity, @Param("now") Instant now);

    /** Single conditional UPDATE putting returned goods back on hand (refused COD parcel). */
    @Modifying(flushAutomatically = true)
    @Query("update InventoryEntity i "
            + "set i.quantityOnHand = i.quantityOnHand + :quantity, "
            + "i.version = i.version + 1, i.updatedAt = :now "
            + "where i.variantId = :variantId")
    int returnStock(@Param("variantId") Long variantId, @Param("quantity") int quantity, @Param("now") Instant now);
}
