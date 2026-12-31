package com.couzydrezz.order.repository;

import com.couzydrezz.order.entity.OrderEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<OrderEntity, Long>, JpaSpecificationExecutor<OrderEntity> {

    Optional<OrderEntity> findByOrderNumber(String orderNumber);

    Optional<OrderEntity> findByOrderNumberAndUserId(String orderNumber, Long userId);

    Optional<OrderEntity> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    boolean existsByOrderNumber(String orderNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrderEntity o where o.orderNumber = :orderNumber")
    Optional<OrderEntity> findByOrderNumberForUpdate(@Param("orderNumber") String orderNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrderEntity o where o.id = :orderId")
    Optional<OrderEntity> findByIdForUpdate(@Param("orderId") Long orderId);

    long countByUserIdAndPaymentMethodAndStatusNotIn(
            Long userId, String paymentMethod, Collection<String> statuses);

    Page<OrderEntity> findByUserId(Long userId, Pageable pageable);

    Page<OrderEntity> findByUserIdAndStatus(Long userId, String status, Pageable pageable);

    @Query("select o from OrderEntity o "
            + "where o.status = 'AWAITING_PAYMENT' and o.stockReservedUntil is not null "
            + "and o.stockReservedUntil <= :now order by o.stockReservedUntil asc, o.id asc")
    List<OrderEntity> findExpiredAwaitingPayment(@Param("now") Instant now, Pageable pageable);

    @Query("select o.id from OrderEntity o "
            + "where lower(o.orderNumber) like lower(concat('%', :q, '%')) escape '!' order by o.id asc")
    List<Long> findIdsByOrderNumberContaining(@Param("q") String query);
}
