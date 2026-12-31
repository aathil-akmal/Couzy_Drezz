package com.couzydrezz.payment.repository;

import com.couzydrezz.payment.entity.PaymentEventEntity;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentEventRepository extends JpaRepository<PaymentEventEntity, Long> {

    boolean existsByProviderAndProviderEventId(String provider, String providerEventId);

    List<PaymentEventEntity> findByPaymentIdOrderByIdAsc(Long paymentId);

    List<PaymentEventEntity> findByProviderOrderByIdAsc(String provider);

    @Query("select distinct e.paymentId from PaymentEventEntity e "
            + "where e.processingResult = :processingResult and e.paymentId is not null "
            + "and not exists (select r.id from RefundEntity r where r.paymentId = e.paymentId) "
            + "order by e.paymentId asc")
    List<Long> findPaymentIdsWithResultAndNoRefund(
            @Param("processingResult") String processingResult, Pageable pageable);
}
