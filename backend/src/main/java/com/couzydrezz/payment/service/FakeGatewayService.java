package com.couzydrezz.payment.service;

import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.order.api.OrderPaymentContext;
import com.couzydrezz.order.api.OrderPaymentPort;
import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.dto.FakeGatewayControlResponse;
import com.couzydrezz.payment.dto.FakeGatewaySimulationRequest;
import com.couzydrezz.payment.dto.FakeGatewaySimulationResponse;
import com.couzydrezz.payment.entity.PaymentEntity;
import com.couzydrezz.payment.gateway.FakePaymentGateway;
import com.couzydrezz.payment.repository.PaymentRepository;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Local simulator used by the SPA fake-gateway page. Only available while the
 * fake adapter is active; it posts a correctly signed notification through the
 * exact same webhook pipeline as an external gateway.
 */
@Service
public class FakeGatewayService {

    private final PaymentGateway gateway;
    private final PaymentRepository paymentRepository;
    private final OrderPaymentPort orderPaymentPort;
    private final PaymentWebhookService webhookService;

    public FakeGatewayService(
            PaymentGateway gateway,
            PaymentRepository paymentRepository,
            OrderPaymentPort orderPaymentPort,
            PaymentWebhookService webhookService) {
        this.gateway = gateway;
        this.paymentRepository = paymentRepository;
        this.orderPaymentPort = orderPaymentPort;
        this.webhookService = webhookService;
    }

    public FakeGatewaySimulationResponse simulate(
            long userId, String paymentReference, FakeGatewaySimulationRequest request) {
        if (!(gateway instanceof FakePaymentGateway fakeGateway)) {
            throw resourceNotFound();
        }
        PaymentEntity payment = paymentRepository
                .findByProviderAndProviderReference(fakeGateway.providerKey(), paymentReference)
                .orElseThrow(FakeGatewayService::resourceNotFound);
        OrderPaymentContext order = orderPaymentPort
                .findOrderPaymentContext(payment.getOrderId())
                .orElseThrow(FakeGatewayService::resourceNotFound);
        if (order.userId() != userId) {
            throw resourceNotFound();
        }
        String outcome = request.outcome();
        String statusCode = switch (outcome) {
            case "SUCCESS" -> "2";
            case "FAILED" -> "-2";
            default -> "-1";
        };
        String statusMessage = switch (outcome) {
            case "SUCCESS" -> "Payment successful";
            case "FAILED" -> "Payment declined";
            default -> "Payment cancelled";
        };
        String rawBody = fakeGateway.signedNotificationBody(
                order.orderNumber(),
                payment.getProviderReference(),
                payment.getAmount(),
                payment.getCurrency(),
                statusCode,
                "VISA",
                statusMessage);
        webhookService.handleWebhook(
                fakeGateway.providerKey().toLowerCase(), rawBody, "application/x-www-form-urlencoded", Map.of());
        OrderPaymentContext updated = orderPaymentPort.findOrderPaymentContext(order.orderId()).orElse(order);
        return new FakeGatewaySimulationResponse(updated.orderNumber(), outcome, updated.status());
    }

    /** Test/demo control: script the next refund call outcome for an existing fake payment. */
    public FakeGatewayControlResponse scriptRefundOutcome(String paymentReference, String outcome) {
        FakePaymentGateway fakeGateway = requireFakeGateway();
        requireFakePayment(fakeGateway, paymentReference);
        fakeGateway.scriptRefundOutcome(paymentReference, outcome);
        return new FakeGatewayControlResponse(paymentReference, outcome, "Refund outcome scripted.");
    }

    /** Test/demo control: mark an accepted fake refund as confirmed at the provider. */
    public FakeGatewayControlResponse confirmRefund(String paymentReference) {
        FakePaymentGateway fakeGateway = requireFakeGateway();
        requireFakePayment(fakeGateway, paymentReference);
        fakeGateway.confirmRefund(paymentReference);
        return new FakeGatewayControlResponse(paymentReference, "CONFIRMED", "Refund marked REFUNDED at fake gateway.");
    }

    /** Test/demo control: script the next fetchStatus response for a pending fake payment. */
    public FakeGatewayControlResponse scriptPaymentStatus(String paymentReference, String outcome) {
        FakePaymentGateway fakeGateway = requireFakeGateway();
        requireFakePayment(fakeGateway, paymentReference);
        fakeGateway.scriptPaymentStatus(paymentReference, outcome, null, null);
        return new FakeGatewayControlResponse(paymentReference, outcome, "Payment status scripted.");
    }

    private FakePaymentGateway requireFakeGateway() {
        if (!(gateway instanceof FakePaymentGateway fakeGateway)) {
            throw resourceNotFound();
        }
        return fakeGateway;
    }

    private void requireFakePayment(FakePaymentGateway fakeGateway, String paymentReference) {
        paymentRepository
                .findByProviderAndProviderReference(fakeGateway.providerKey(), paymentReference)
                .orElseThrow(FakeGatewayService::resourceNotFound);
    }

    private static ApiException resourceNotFound() {
        return new ApiException(
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                "Resource not found",
                "The fake gateway session does not exist.");
    }
}
