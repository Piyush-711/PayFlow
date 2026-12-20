package com.payflow.dto;

import com.payflow.domain.enums.PaymentStatus;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class PaymentDtos {

    public record CreatePaymentRequest(
            @NotBlank @Email String customerEmail,
            @NotBlank @Size(max = 255) String customerName,
            @NotNull @Min(50) @Max(100_000_000) Long amountCents,
            @NotBlank @Pattern(regexp = "^[A-Z]{3}$", message = "Currency must be a 3-letter ISO code") String currency,
            @NotBlank String paymentMethodBrand,
            @NotBlank @Pattern(regexp = "^\\d{4}$", message = "Last 4 digits must be 4 numeric digits") String paymentMethodLast4,
            @Size(max = 500) String description,
            String merchantId
    ) {}

    public record TransitionRequest(
            String reason
    ) {}

    public record PaymentResponse(
            UUID id,
            String publicId,
            String merchantId,
            String customerEmail,
            String customerName,
            Long amountCents,
            String currency,
            PaymentStatus status,
            Set<PaymentStatus> allowedNextStates,
            String paymentMethodBrand,
            String paymentMethodLast4,
            String description,
            String idempotencyKey,
            boolean idempotencyReplayed,
            Instant createdAt,
            Instant authorizedAt,
            Instant capturedAt,
            Instant refundedAt,
            Instant updatedAt
    ) {}

    public record PaymentTransitionDto(
            UUID id,
            PaymentStatus fromStatus,
            PaymentStatus toStatus,
            String actor,
            String reason,
            Instant createdAt
    ) {}

    public record PaymentDetailResponse(
            PaymentResponse payment,
            List<PaymentTransitionDto> transitions,
            List<LedgerDtos.LedgerEntryDto> ledgerEntries
    ) {}

    public record PaymentSummaryMetrics(
            long totalCount,
            long createdCount,
            long authorizedCount,
            long capturedCount,
            long refundedCount,
            long grossVolumeCents,
            long refundedVolumeCents,
            long netVolumeCents,
            double captureRatePercent
    ) {}
}
