package com.couzydrezz.payment.repository;

import com.couzydrezz.payment.entity.PaymentEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<PaymentEntity, Long> {

    Optional<PaymentEntity> findByIdempotencyKey(String idempotencyKey);

    Optional<PaymentEntity> findByProviderAndProviderReference(String provider, String providerReference);

    Optional<PaymentEntity> findFirstByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);

    List<PaymentEntity> findByOrderIdOrderByCreatedAtAscIdAsc(Long orderId);

    List<PaymentEntity> findByOrderIdAndStatusOrderByIdAsc(Long orderId, String status);

    Optional<PaymentEntity> findFirstByOrderIdAndStatusOrderByCreatedAtDescIdDesc(Long orderId, String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentEntity p where p.id = :id")
    Optional<PaymentEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentEntity p where p.provider = :provider and p.providerReference = :reference")
    Optional<PaymentEntity> findByProviderAndReferenceForUpdate(
            @Param("provider") String provider, @Param("reference") String reference);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentEntity p where p.orderId = :orderId and p.status = 'PENDING' order by p.id asc")
    List<PaymentEntity> findPendingForUpdate(@Param("orderId") Long orderId);
}
