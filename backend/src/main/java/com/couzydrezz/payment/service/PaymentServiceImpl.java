package com.couzydrezz.payment.service;

import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.payment.api.PaymentAttemptCommand;
import com.couzydrezz.payment.api.PaymentAttemptView;
import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.api.PaymentService;
import com.couzydrezz.payment.entity.PaymentEntity;
import com.couzydrezz.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Payment attempts behind the published {@link PaymentService} port (Sections 6.6 and 9.2). */
@Service
public class PaymentServiceImpl implements PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentGateway gateway;
    private final PaymentStateMachine stateMachine;
    private final Clock clock;

    public PaymentServiceImpl(
            PaymentRepository paymentRepository,
            PaymentGateway gateway,
            PaymentStateMachine stateMachine,
            Clock clock) {
        this.paymentRepository = paymentRepository;
        this.gateway = gateway;
        this.stateMachine = stateMachine;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public PaymentAttemptView createAttempt(PaymentAttemptCommand command) {
        Optional<PaymentEntity> byKey = paymentRepository.findByIdempotencyKey(command.idempotencyKey());
        if (byKey.isPresent()) {
            PaymentEntity existing = byKey.get();
            if (existing.getOrderId().equals(command.orderId())
                    && existing.getIdempotencyRequestHash().equals(command.idempotencyRequestHash())) {
                return toView(existing);
            }
            throw idempotencyReused();
        }
        List<PaymentEntity> pending = paymentRepository.findPendingForUpdate(command.orderId());
        if (!pending.isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATE_TRANSITION",
                    "Invalid state transition",
                    "This order already has a pending payment attempt.");
        }
        boolean cod = "COD".equalsIgnoreCase(command.paymentMethod());
        String provider = cod ? PaymentEntity.PROVIDER_COD : gateway.providerKey();
        String reference = cod ? null : gateway.newPaymentReference();
        Instant now = clock.instant();
        BigDecimal amount = command.amount().setScale(2, RoundingMode.HALF_UP);
        PaymentEntity payment = new PaymentEntity(
                command.orderId(),
                provider,
                reference,
                amount,
                command.currency(),
                command.idempotencyKey(),
                command.idempotencyRequestHash(),
                now);
        PaymentEntity saved = paymentRepository.saveAndFlush(payment);
        return toView(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PaymentAttemptView> findByIdempotencyKey(String idempotencyKey) {
        return paymentRepository.findByIdempotencyKey(idempotencyKey).map(PaymentServiceImpl::toView);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PaymentAttemptView> findById(long paymentId) {
        return paymentRepository.findById(paymentId).map(PaymentServiceImpl::toView);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PaymentAttemptView> findLatestByOrderId(long orderId) {
        return paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId).map(PaymentServiceImpl::toView);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentAttemptView> findByOrderId(long orderId) {
        return paymentRepository.findByOrderIdOrderByCreatedAtAscIdAsc(orderId).stream()
                .map(PaymentServiceImpl::toView)
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateRedirectUrl(long paymentId, String redirectUrl) {
        PaymentEntity payment = paymentRepository
                .findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found", "The payment does not exist."));
        if (redirectUrl != null && !redirectUrl.isBlank() && !redirectUrl.equals(payment.getRedirectUrl())) {
            payment.setRedirectUrl(redirectUrl.length() > 1500 ? redirectUrl.substring(0, 1500) : redirectUrl);
            payment.touch(clock.instant());
            paymentRepository.saveAndFlush(payment);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentAttemptView> findPendingOlderThan(java.time.Instant cutoff, int limit) {
        int bounded = Math.max(1, Math.min(limit, 200));
        return paymentRepository
                .findPendingOlderThan(cutoff, org.springframework.data.domain.PageRequest.of(0, bounded))
                .stream()
                .map(PaymentServiceImpl::toView)
                .toList();
    }

    @Override
    @Transactional
    public boolean confirmCodPayment(long orderId, Instant paidAt) {
        PaymentEntity payment = paymentRepository
                .findFirstByOrderIdAndProviderOrderByCreatedAtDescIdDesc(orderId, PaymentEntity.PROVIDER_COD)
                .orElseThrow(() -> invalidTransition("This order has no cash-on-delivery payment."));
        if (PaymentEntity.STATUS_PAID.equals(payment.getStatus())) {
            return false;
        }
        stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_PAID);
        payment.markPaid(paidAt == null ? clock.instant() : paidAt);
        paymentRepository.saveAndFlush(payment);
        return true;
    }

    @Override
    @Transactional
    public boolean cancelCodPayment(long orderId, Instant now) {
        PaymentEntity payment = paymentRepository
                .findFirstByOrderIdAndProviderOrderByCreatedAtDescIdDesc(orderId, PaymentEntity.PROVIDER_COD)
                .orElseThrow(() -> invalidTransition("This order has no cash-on-delivery payment."));
        if (PaymentEntity.STATUS_CANCELLED.equals(payment.getStatus())) {
            return false;
        }
        stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_CANCELLED);
        payment.markCancelled(now == null ? clock.instant() : now);
        paymentRepository.saveAndFlush(payment);
        return true;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int cancelPendingAttempts(long orderId) {
        List<PaymentEntity> pending = paymentRepository.findPendingForUpdate(orderId);
        Instant now = clock.instant();
        for (PaymentEntity payment : pending) {
            stateMachine.assertTransition(payment.getStatus(), PaymentEntity.STATUS_CANCELLED);
            payment.markCancelled(now);
        }
        if (!pending.isEmpty()) {
            paymentRepository.saveAllAndFlush(pending);
        }
        return pending.size();
    }

    private static PaymentAttemptView toView(PaymentEntity payment) {
        return new PaymentAttemptView(
                payment.getId(),
                payment.getOrderId(),
                payment.getProvider(),
                payment.getProviderReference(),
                payment.getStatus(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getMethodDetail(),
                payment.getRedirectUrl(),
                payment.getFailureCode(),
                payment.getFailureMessage(),
                payment.getIdempotencyKey(),
                payment.getIdempotencyRequestHash(),
                payment.getPaidAt(),
                payment.getRefundedAt(),
                payment.getCreatedAt(),
                payment.getUpdatedAt(),
                payment.getVersion());
    }

    private static ApiException invalidTransition(String detail) {
        return new ApiException(
                HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", "Invalid state transition", detail);
    }

    private static ApiException idempotencyReused() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "IDEMPOTENCY_KEY_REUSED",
                "Idempotency key reused",
                "This Idempotency-Key was already used with a different request payload.");
    }
}
