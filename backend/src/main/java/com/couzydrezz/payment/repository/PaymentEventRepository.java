package com.couzydrezz.payment.repository;

import com.couzydrezz.payment.entity.PaymentEventEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentEventRepository extends JpaRepository<PaymentEventEntity, Long> {

    boolean existsByProviderAndProviderEventId(String provider, String providerEventId);

    List<PaymentEventEntity> findByPaymentIdOrderByIdAsc(Long paymentId);

    List<PaymentEventEntity> findByProviderOrderByIdAsc(String provider);
}
