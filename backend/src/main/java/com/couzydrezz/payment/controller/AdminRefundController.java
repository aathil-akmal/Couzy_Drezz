package com.couzydrezz.payment.controller;

import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.payment.api.RefundService;
import com.couzydrezz.payment.api.RefundSummaryResponse;
import com.couzydrezz.payment.api.RefundView;
import com.couzydrezz.payment.dto.AdminRefundDetailResponse;
import com.couzydrezz.payment.dto.RefundNoteRequest;
import com.couzydrezz.payment.service.AdminPaymentService;
import com.couzydrezz.security.AuthenticatedUser;
import com.couzydrezz.security.RequestInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin refund list, detail, confirmation and cancellation (Section 7.15). */
@RestController
@RequestMapping("/api/v1/admin/refunds")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin refunds", description = "Admin refund list, detail, confirmation and cancellation")
public class AdminRefundController {

    private final AdminPaymentService adminPaymentService;
    private final RefundService refundService;
    private final RequestInfo requestInfo;

    public AdminRefundController(
            AdminPaymentService adminPaymentService, RefundService refundService, RequestInfo requestInfo) {
        this.adminPaymentService = adminPaymentService;
        this.refundService = refundService;
        this.requestInfo = requestInfo;
    }

    @GetMapping
    @Operation(summary = "Paged refund list; filters status, mode, from, to")
    public PageResponse<RefundSummaryResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        Instant fromInstant = parseInstant(from, false, "from");
        Instant toInstant = parseInstant(to, true, "to");
        PageResponse<RefundView> result =
                refundService.listRefunds(status, mode, fromInstant, toInstant, page, pageSize);
        return PageResponse.of(
                result.items().stream().map(RefundSummaryResponse::from).toList(),
                result.page(),
                result.pageSize(),
                result.totalItems());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Refund detail with payment, order, provider reference and confirmation history")
    public AdminRefundDetailResponse detail(@PathVariable long id) {
        return adminPaymentService.refundDetail(id);
    }

    @PostMapping("/{id}/confirm")
    @Operation(summary = "Confirm that the money has gone back (PROCESSING|MANUAL_PENDING to COMPLETED, payment REFUNDED)")
    public RefundSummaryResponse confirm(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable long id,
            @Valid @RequestBody(required = false) RefundNoteRequest request,
            HttpServletRequest httpRequest) {
        RefundView refund = adminPaymentService.confirmRefund(
                id,
                request == null ? null : request.note(),
                principal.userId(),
                requestInfo.ip(httpRequest),
                RequestInfo.userAgent(httpRequest));
        return RefundSummaryResponse.from(refund);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Withdraw a refund that has not executed yet (REQUESTED|MANUAL_PENDING to CANCELLED, payment PAID)")
    public RefundSummaryResponse cancel(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable long id,
            @Valid @RequestBody(required = false) RefundNoteRequest request,
            HttpServletRequest httpRequest) {
        RefundView refund = adminPaymentService.cancelRefund(
                id,
                request == null ? null : request.note(),
                principal.userId(),
                requestInfo.ip(httpRequest),
                RequestInfo.userAgent(httpRequest));
        return RefundSummaryResponse.from(refund);
    }

    private static Instant parseInstant(String raw, boolean endOfDay, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        try {
            if (value.length() == 10 && value.charAt(4) == '-' && value.charAt(7) == '-') {
                LocalDate date = LocalDate.parse(value);
                return endOfDay
                        ? date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1000)
                        : date.atStartOfDay(ZoneOffset.UTC).toInstant();
            }
            return Instant.parse(value);
        } catch (DateTimeParseException exception) {
            throw new com.couzydrezz.common.exception.ApiException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "Validation failed",
                    "One or more fields are invalid.",
                    java.util.List.of(new com.couzydrezz.common.api.FieldViolation(
                            field, "Date must be an ISO-8601 instant or yyyy-MM-dd.")));
        }
    }
}
