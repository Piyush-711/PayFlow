package com.payflow.service;

import com.payflow.domain.entity.LedgerAccount;
import com.payflow.domain.entity.LedgerEntry;
import com.payflow.domain.entity.LedgerJournal;
import com.payflow.domain.entity.Payment;
import com.payflow.domain.enums.AccountType;
import com.payflow.domain.enums.EntryType;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceTest {

    @Mock private PaymentRepository paymentRepository;
    @Mock private LedgerJournalRepository journalRepository;
    @Mock private LedgerEntryRepository entryRepository;
    @Mock private LedgerAccountRepository accountRepository;
    @Mock private ReconciliationRunRepository runRepository;
    @Mock private ReconciliationDiscrepancyRepository discrepancyRepository;

    private ReconciliationService reconciliationService;

    @BeforeEach
    void setUp() {
        reconciliationService = new ReconciliationService(
                paymentRepository, journalRepository, entryRepository,
                accountRepository, runRepository, discrepancyRepository);
    }

    @Test
    void detectsMissingLedgerEntryWhenCapturedPaymentHasNoCaptureJournal() {
        Payment captured = new Payment();
        captured.setId(UUID.randomUUID());
        captured.setPublicId("pay_missing_ledger");
        captured.setMerchantId("merch_acme_01");
        captured.setAmountCents(5000L);
        captured.setCurrency("USD");
        captured.setStatus(PaymentStatus.CAPTURED);

        when(paymentRepository.findAll()).thenReturn(List.of(captured));
        when(journalRepository.findByPaymentIdAndEventType(captured.getId(), "CAPTURE")).thenReturn(Optional.empty());
        when(accountRepository.findAll()).thenReturn(List.of());

        var result = reconciliationService.runReconciliation("admin@payflow.dev");

        assertThat(result.status()).isEqualTo("DISCREPANCY_FOUND");
        assertThat(result.discrepancyCount()).isEqualTo(2); // missing journal + aggregate mismatch
        assertThat(result.discrepancies())
                .extracting("issueType")
                .contains("MISSING_CAPTURE_LEDGER_ENTRY", "AGGREGATE_LEDGER_MISMATCH");
    }

    @Test
    void reportsMatchedWhenPaymentsAndDoubleEntryLedgerReconcileExactly() {
        Payment captured = new Payment();
        captured.setId(UUID.randomUUID());
        captured.setPublicId("pay_ok");
        captured.setMerchantId("merch_acme_01");
        captured.setAmountCents(10000L);
        captured.setCurrency("USD");
        captured.setStatus(PaymentStatus.CAPTURED);

        UUID journalId = UUID.randomUUID();
        LedgerJournal journal = new LedgerJournal(journalId, captured.getId(), "CAPTURE", "Capture", Instant.now());
        LedgerAccount merchantAccount = new LedgerAccount(UUID.randomUUID(), "MERCHANT_AVAILABLE:merch_acme_01:USD",
                "merch_acme_01", AccountType.LIABILITY, "USD", Instant.now());

        when(paymentRepository.findAll()).thenReturn(List.of(captured));
        when(journalRepository.findByPaymentIdAndEventType(captured.getId(), "CAPTURE")).thenReturn(Optional.of(journal));
        when(entryRepository.findByJournalId(journalId)).thenReturn(List.of(
                new LedgerEntry(UUID.randomUUID(), journalId, UUID.randomUUID(), captured.getId(), EntryType.DEBIT, 10000L, "USD", Instant.now()),
                new LedgerEntry(UUID.randomUUID(), journalId, merchantAccount.getId(), captured.getId(), EntryType.CREDIT, 10000L, "USD", Instant.now())
        ));
        when(accountRepository.findAll()).thenReturn(List.of(merchantAccount));
        when(entryRepository.calculateNetBalanceForAccount(merchantAccount.getId())).thenReturn(10000L);

        var result = reconciliationService.runReconciliation("SYSTEM_SCHEDULER");

        assertThat(result.status()).isEqualTo("MATCHED");
        assertThat(result.discrepancyCount()).isZero();
        assertThat(result.matchedCount()).isEqualTo(1);
        assertThat(result.ledgerNetMerchantCents()).isEqualTo(10000L);
    }
}
