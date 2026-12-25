package com.couzydrezz.catalog.repository;

import com.couzydrezz.catalog.entity.ProductImageEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductImageRepository extends JpaRepository<ProductImageEntity, Long> {

    List<ProductImageEntity> findByProductIdOrderByDisplayOrderAscIdAsc(Long productId);

    List<ProductImageEntity> findByProductIdInOrderByProductIdAscDisplayOrderAscIdAsc(Collection<Long> productIds);

    Optional<ProductImageEntity> findByIdAndProductId(Long id, Long productId);

    boolean existsByProductIdAndPrimaryTrue(Long productId);

    List<ProductImageEntity> findByProductIdAndPrimaryTrue(Long productId);
}
