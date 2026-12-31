package com.couzydrezz.payment.controller;

import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.payment.api.RefundSummaryResponse;
import com.couzydrezz.payment.api.RefundView;
import com.couzydrezz.payment.dto.AdminPaymentDetailResponse;
import com.couzydrezz.payment.dto.AdminPaymentSummaryResponse;
import com.couzydrezz.payment.dto.CreateRefundRequest;
import com.couzydrezz.payment.service.AdminPaymentService;
import com.couzydrezz.security.AuthenticatedUser;
import com.couzydrezz.security.RequestInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin payment monitoring, detail and refund initiation (Section 7.15). */
@RestController
@RequestMapping("/api/v1/admin/payments")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin payments", description = "Admin payment monitoring, detail and refund initiation")
public class AdminPaymentController {

    private final AdminPaymentService adminPaymentService;
    private final RequestInfo requestInfo;

    public AdminPaymentController(AdminPaymentService adminPaymentService, RequestInfo requestInfo) {
        this.adminPaymentService = adminPaymentService;
        this.requestInfo = requestInfo;
    }

    @GetMapping
    @Operation(summary = "Paged payment monitoring; filters status, provider, from, to, q, stuck and refund-pending")
    public PageResponse<AdminPaymentSummaryResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String provider,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean stuck,
            @RequestParam(name = "refundPending", required = false) Boolean refundPending,
            @RequestParam(name = "refund-pending", required = false) Boolean refundPendingAlias,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        Boolean effectiveRefundPending = refundPending != null ? refundPending : refundPendingAlias;
        return adminPaymentService.list(
                status, provider, from, to, q, stuck, effectiveRefundPending, page, pageSize);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Payment detail with linked order summary, attempts, processed webhook events and refunds")
    public AdminPaymentDetailResponse detail(@PathVariable long id) {
        return adminPaymentService.detail(id);
    }

    @PostMapping("/{id}/refunds")
    @Operation(summary = "Start a full refund for a PAID payment (requires Idempotency-Key; asynchronous 202)")
    public ResponseEntity<RefundSummaryResponse> requestRefund(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable long id,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateRefundRequest request,
            HttpServletRequest httpRequest) {
        RefundView refund = adminPaymentService.requestRefund(
                id,
                idempotencyKey,
                request.amount(),
                request.reason(),
                request.note(),
                principal.userId(),
                requestInfo.ip(httpRequest),
                RequestInfo.userAgent(httpRequest),
                httpRequest.getMethod(),
                httpRequest.getRequestURI());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(RefundSummaryResponse.from(refund));
    }
}
