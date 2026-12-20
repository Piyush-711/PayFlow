package com.payflow.controller;

import com.payflow.domain.enums.PaymentStatus;
import com.payflow.dto.PaymentDtos.*;
import com.payflow.security.PayflowUserDetails;
import com.payflow.service.IdempotencyService;
import com.payflow.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<PaymentResponse> createPayment(
            @Valid @RequestBody CreatePaymentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal PayflowUserDetails actor) {

        IdempotencyService.IdempotencyResult<PaymentResponse> result =
                paymentService.createPayment(request, idempotencyKey, actor);

        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .header("X-Idempotency-Replayed", String.valueOf(result.replayed()))
                .body(result.value());
    }

    @PostMapping("/{id}/authorize")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<PaymentResponse> authorizePayment(
            @PathVariable UUID id,
            @RequestBody(required = false) TransitionRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal PayflowUserDetails actor) {

        String reason = request != null ? request.reason() : null;
        IdempotencyService.IdempotencyResult<PaymentResponse> result =
                paymentService.transitionPayment(id, PaymentStatus.AUTHORIZED, reason, idempotencyKey, actor);

        return ResponseEntity.ok()
                .header("X-Idempotency-Replayed", String.valueOf(result.replayed()))
                .body(result.value());
    }

    @PostMapping("/{id}/capture")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<PaymentResponse> capturePayment(
            @PathVariable UUID id,
            @RequestBody(required = false) TransitionRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal PayflowUserDetails actor) {

        String reason = request != null ? request.reason() : null;
        IdempotencyService.IdempotencyResult<PaymentResponse> result =
                paymentService.transitionPayment(id, PaymentStatus.CAPTURED, reason, idempotencyKey, actor);

        return ResponseEntity.ok()
                .header("X-Idempotency-Replayed", String.valueOf(result.replayed()))
                .body(result.value());
    }

    @PostMapping("/{id}/refund")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<PaymentResponse> refundPayment(
            @PathVariable UUID id,
            @RequestBody(required = false) TransitionRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal PayflowUserDetails actor) {

        String reason = request != null ? request.reason() : null;
        IdempotencyService.IdempotencyResult<PaymentResponse> result =
                paymentService.transitionPayment(id, PaymentStatus.REFUNDED, reason, idempotencyKey, actor);

        return ResponseEntity.ok()
                .header("X-Idempotency-Replayed", String.valueOf(result.replayed()))
                .body(result.value());
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<List<PaymentResponse>> listPayments(
            @RequestParam(required = false) PaymentStatus status,
            @AuthenticationPrincipal PayflowUserDetails actor) {
        return ResponseEntity.ok(paymentService.listPayments(actor, status));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<PaymentDetailResponse> getPaymentDetail(
            @PathVariable UUID id,
            @AuthenticationPrincipal PayflowUserDetails actor) {
        return ResponseEntity.ok(paymentService.getPaymentDetail(id, actor));
    }

    @GetMapping("/metrics")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<PaymentSummaryMetrics> getMetrics(@AuthenticationPrincipal PayflowUserDetails actor) {
        return ResponseEntity.ok(paymentService.getSummaryMetrics(actor));
    }
}
