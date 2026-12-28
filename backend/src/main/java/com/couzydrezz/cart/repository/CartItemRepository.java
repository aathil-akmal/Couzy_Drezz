package com.couzydrezz.cart.repository;

import com.couzydrezz.cart.entity.CartItemEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartItemRepository extends JpaRepository<CartItemEntity, Long> {

    List<CartItemEntity> findByCartIdOrderByIdAsc(Long cartId);

    Optional<CartItemEntity> findByCartIdAndVariantId(Long cartId, Long variantId);

    void deleteByCartId(Long cartId);

    boolean existsByVariantId(Long variantId);
}
