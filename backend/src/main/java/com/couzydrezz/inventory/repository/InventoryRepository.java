package com.couzydrezz.inventory.repository;

import com.couzydrezz.inventory.entity.InventoryEntity;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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
}
