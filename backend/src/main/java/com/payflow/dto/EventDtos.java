package com.payflow.dto;

import com.payflow.domain.enums.KafkaEventStatus;
import com.payflow.domain.enums.PaymentEventType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class EventDtos {

    public record PaymentKafkaEvent(
            String eventId,
            UUID paymentId,
            String publicId,
            String merchantId,
            PaymentEventType eventType,
            Long amountCents,
            String currency,
            String status,
            Instant occurredAt,
            boolean simulateFailure
    ) {}

    public record KafkaEventLogDto(
            UUID id,
            String eventId,
            UUID paymentId,
            String eventType,
            String topic,
            String payload,
            KafkaEventStatus status,
            int retryCount,
            String lastError,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record EventPipelineStatusResponse(
            long totalEvents,
            long processedCount,
            long retryingCount,
            long dlqCount,
            boolean simulateFailureEnabled,
            List<KafkaEventLogDto> events
    ) {}

    public record ReconciliationDiscrepancyDto(
            UUID id,
            UUID paymentId,
            String issueType,
            Long expectedCents,
            Long actualCents,
            String details,
            boolean resolved
    ) {}

    public record ReconciliationRunDto(
            UUID id,
            Instant runAt,
            String triggeredBy,
            int totalPaymentsChecked,
            int matchedCount,
            int discrepancyCount,
            Long totalCapturedCents,
            Long totalRefundedCents,
            Long ledgerNetMerchantCents,
            String status,
            List<ReconciliationDiscrepancyDto> discrepancies
    ) {}
}
