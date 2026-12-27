package com.couzydrezz.catalog.repository;

import com.couzydrezz.catalog.entity.ProductColorEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductColorRepository extends JpaRepository<ProductColorEntity, Long> {

    List<ProductColorEntity> findByProductIdOrderByDisplayOrderAscIdAsc(Long productId);

    List<ProductColorEntity> findByProductIdInOrderByProductIdAscDisplayOrderAscIdAsc(Collection<Long> productIds);

    Optional<ProductColorEntity> findByIdAndProductId(Long id, Long productId);

    Optional<ProductColorEntity> findByProductIdAndColorId(Long productId, Long colorId);

    boolean existsByColorId(Long colorId);
}
