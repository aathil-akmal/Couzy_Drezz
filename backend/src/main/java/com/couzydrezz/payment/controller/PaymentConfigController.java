package com.couzydrezz.payment.controller;

import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.dto.PaymentConfigResponse;
import com.couzydrezz.payment.gateway.FakePaymentGateway;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public, non-secret payment configuration used by the storefront. */
@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payments", description = "Public payment capability configuration")
public class PaymentConfigController {

    private final PaymentGateway gateway;

    public PaymentConfigController(PaymentGateway gateway) {
        this.gateway = gateway;
    }

    @GetMapping("/config")
    @Operation(summary = "Report whether the fake payment gateway simulator is active")
    public PaymentConfigResponse config() {
        return new PaymentConfigResponse(gateway instanceof FakePaymentGateway);
    }
}
