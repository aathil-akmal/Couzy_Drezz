package com.couzydrezz.catalog.repository;

import com.couzydrezz.catalog.entity.ProductVariantEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductVariantRepository extends JpaRepository<ProductVariantEntity, Long> {

    List<ProductVariantEntity> findByProductColorIdInOrderByIdAsc(Collection<Long> productColorIds);

    Optional<ProductVariantEntity> findByProductColorIdAndSizeId(Long productColorId, Long sizeId);

    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(String sku, Long id);

    boolean existsBySizeId(Long sizeId);

    @Query("select count(v) from ProductVariantEntity v, ProductColorEntity pc, SizeEntity s "
            + "where v.productColorId = pc.id and v.sizeId = s.id "
            + "and pc.productId = :productId and v.active = true and pc.active = true and s.active = true")
    long countPublishableActiveVariants(@Param("productId") Long productId);

    @Query("select v.id from ProductVariantEntity v, ProductColorEntity pc, ProductEntity p "
            + "where v.productColorId = pc.id and pc.productId = p.id "
            + "and (lower(v.sku) like lower(:pattern) escape '!' "
            + "or lower(p.name) like lower(:pattern) escape '!') "
            + "order by v.id asc")
    List<Long> findIdsMatching(@Param("pattern") String pattern);
}
