package com.couzydrezz.order.repository;

import com.couzydrezz.order.entity.OrderItemEntity;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderItemRepository extends JpaRepository<OrderItemEntity, Long> {

    List<OrderItemEntity> findByOrderIdOrderByIdAsc(Long orderId);

    @Query("select i.orderId, sum(i.quantity) from OrderItemEntity i "
            + "where i.orderId in :orderIds group by i.orderId")
    List<Object[]> sumQuantitiesByOrderIds(@Param("orderIds") Collection<Long> orderIds);
}
