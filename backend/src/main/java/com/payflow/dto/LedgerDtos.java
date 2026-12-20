package com.payflow.dto;

import com.payflow.domain.enums.AccountType;
import com.payflow.domain.enums.EntryType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class LedgerDtos {

    public record MerchantBalanceResponse(
            String merchantId,
            String currency,
            Long availableBalanceCents,
            Long pendingAuthorizationCents,
            Long totalCapturedCents,
            Long totalRefundedCents,
            boolean cacheHit,
            long lookupLatencyMs,
            Instant computedAt
    ) {}

    public record LedgerAccountSummary(
            UUID id,
            String code,
            String merchantId,
            AccountType accountType,
            String currency,
            Long netBalanceCents
    ) {}

    public record LedgerEntryDto(
            UUID id,
            UUID journalId,
            UUID paymentId,
            String accountCode,
            EntryType entryType,
            Long amountCents,
            String currency,
            Instant createdAt
    ) {}

    public record LedgerJournalDto(
            UUID id,
            UUID paymentId,
            String eventType,
            String description,
            Instant createdAt,
            List<LedgerEntryDto> entries
    ) {}

    public record LedgerOverviewResponse(
            Long totalDebitsCents,
            Long totalCreditsCents,
            boolean balanced,
            List<LedgerAccountSummary> accounts,
            List<LedgerJournalDto> recentJournals
    ) {}
}
