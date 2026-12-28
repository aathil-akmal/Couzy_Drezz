package com.couzydrezz.order.repository;

import com.couzydrezz.order.entity.OrderAddressEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderAddressRepository extends JpaRepository<OrderAddressEntity, Long> {

    List<OrderAddressEntity> findByOrderIdOrderByIdAsc(Long orderId);
}
