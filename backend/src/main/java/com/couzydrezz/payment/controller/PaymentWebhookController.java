package com.couzydrezz.payment.controller;

import com.couzydrezz.payment.dto.WebhookAckResponse;
import com.couzydrezz.payment.service.PaymentWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/**
 * Gateway notifications (Sections 7.8 and 9.3). Reads the raw body so the
 * adapter verifies the signature over exactly what the gateway sent.
 */
@RestController
@RequestMapping("/api/v1/webhooks/payments")
@Tag(name = "Payment webhooks", description = "Signature-verified, idempotent gateway notifications")
public class PaymentWebhookController {

    private final PaymentWebhookService webhookService;

    public PaymentWebhookController(PaymentWebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping(path = "/{provider}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Receive a gateway notification for the named provider (form-encoded raw body)")
    public WebhookAckResponse receive(@PathVariable String provider, HttpServletRequest request) {
        String rawBody;
        try {
            rawBody = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read webhook body.", exception);
        }
        Map<String, String> headers = new LinkedHashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        while (names != null && names.hasMoreElements()) {
            String name = names.nextElement();
            headers.put(name.toLowerCase(), request.getHeader(name));
        }
        webhookService.handleWebhook(provider, rawBody, request.getContentType(), headers);
        return new WebhookAckResponse("OK");
    }
}
