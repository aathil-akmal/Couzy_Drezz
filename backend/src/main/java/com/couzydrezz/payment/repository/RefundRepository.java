package com.couzydrezz.payment.repository;

import com.couzydrezz.payment.entity.RefundEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefundRepository extends JpaRepository<RefundEntity, Long>, JpaSpecificationExecutor<RefundEntity> {

    Optional<RefundEntity> findByIdempotencyKey(String idempotencyKey);

    boolean existsByPaymentId(Long paymentId);

    List<RefundEntity> findByPaymentIdOrderByIdAsc(Long paymentId);

    List<RefundEntity> findByOrderIdOrderByIdAsc(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RefundEntity r where r.id = :id")
    Optional<RefundEntity> findByIdForUpdate(@Param("id") Long id);

    @Query("select r from RefundEntity r "
            + "where r.mode = 'API' and r.status in ('REQUESTED', 'PROCESSING') "
            + "order by r.createdAt asc, r.id asc")
    List<RefundEntity> findApiFollowUpCandidates(Pageable pageable);

    @Query("select r from RefundEntity r "
            + "where r.status = 'MANUAL_PENDING' and r.createdAt <= :cutoff "
            + "order by r.createdAt asc, r.id asc")
    List<RefundEntity> findManualPendingBefore(@Param("cutoff") Instant cutoff, Pageable pageable);
}
