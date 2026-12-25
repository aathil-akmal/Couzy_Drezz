package com.couzydrezz.inventory.repository;

import com.couzydrezz.inventory.entity.InventoryMovementEntity;
import java.util.Collection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Append-only ledger access: only inserts and reads, never updates or deletes. */
public interface InventoryMovementRepository extends JpaRepository<InventoryMovementEntity, Long> {

    Page<InventoryMovementEntity> findByVariantIdOrderByCreatedAtDescIdDesc(Long variantId, Pageable pageable);

    boolean existsByVariantId(Long variantId);

    boolean existsByVariantIdIn(Collection<Long> variantIds);
}
