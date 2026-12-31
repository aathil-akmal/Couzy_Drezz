package com.couzydrezz.payment.controller;

import com.couzydrezz.payment.dto.FakeGatewayControlResponse;
import com.couzydrezz.payment.dto.FakeGatewayPaymentStatusRequest;
import com.couzydrezz.payment.dto.FakeGatewayRefundOutcomeRequest;
import com.couzydrezz.payment.dto.FakeGatewaySimulationRequest;
import com.couzydrezz.payment.dto.FakeGatewaySimulationResponse;
import com.couzydrezz.payment.service.FakeGatewayService;
import com.couzydrezz.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Conditional;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Local-only fake gateway simulation endpoints backing the SPA fake-gateway page and Phase 4A demo script. */
@RestController
@Conditional(FakeGatewayEnabledCondition.class)
@RequestMapping("/api/v1/fake-gateway")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Fake gateway", description = "Local/test payment simulator (active only for the fake adapter)")
public class FakeGatewayController {

    private final FakeGatewayService fakeGatewayService;

    public FakeGatewayController(FakeGatewayService fakeGatewayService) {
        this.fakeGatewayService = fakeGatewayService;
    }

    @PostMapping("/checkout/{paymentReference}/simulate")
    @Operation(summary = "Post a signed fake gateway notification for the caller's payment attempt")
    public FakeGatewaySimulationResponse simulate(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String paymentReference,
            @Valid @RequestBody FakeGatewaySimulationRequest request) {
        return fakeGatewayService.simulate(principal.userId(), paymentReference, request);
    }

    @PostMapping("/refunds/{paymentReference}/outcome")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin demo control: script the next fake refund outcome (ACCEPTED, CONFIRMED, REJECTED, TIMEOUT)")
    public FakeGatewayControlResponse scriptRefundOutcome(
            @PathVariable String paymentReference, @Valid @RequestBody FakeGatewayRefundOutcomeRequest request) {
        return fakeGatewayService.scriptRefundOutcome(paymentReference, request.outcome());
    }

    @PostMapping("/refunds/{paymentReference}/confirm")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin demo control: mark an accepted fake refund as settled (REFUNDED) at the fake provider")
    public FakeGatewayControlResponse confirmRefund(@PathVariable String paymentReference) {
        return fakeGatewayService.confirmRefund(paymentReference);
    }

    @PostMapping("/payments/{paymentReference}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin demo control: script the next fake fetchStatus response for a payment")
    public FakeGatewayControlResponse scriptPaymentStatus(
            @PathVariable String paymentReference, @Valid @RequestBody FakeGatewayPaymentStatusRequest request) {
        return fakeGatewayService.scriptPaymentStatus(paymentReference, request.outcome());
    }
}
