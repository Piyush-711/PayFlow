package com.payflow.service;

import com.payflow.domain.entity.*;
import com.payflow.domain.enums.AccountType;
import com.payflow.domain.enums.EntryType;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.dto.EventDtos.ReconciliationDiscrepancyDto;
import com.payflow.dto.EventDtos.ReconciliationRunDto;
import com.payflow.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Off-the-real-time-path double-entry reconciliation engine.
 * Verifies every captured/refunded payment has balanced ledger postings and aggregate totals match.
 */
@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    private final PaymentRepository paymentRepository;
    private final LedgerJournalRepository journalRepository;
    private final LedgerEntryRepository entryRepository;
    private final LedgerAccountRepository accountRepository;
    private final ReconciliationRunRepository runRepository;
    private final ReconciliationDiscrepancyRepository discrepancyRepository;

    public ReconciliationService(
            PaymentRepository paymentRepository,
            LedgerJournalRepository journalRepository,
            LedgerEntryRepository entryRepository,
            LedgerAccountRepository accountRepository,
            ReconciliationRunRepository runRepository,
            ReconciliationDiscrepancyRepository discrepancyRepository) {
        this.paymentRepository = paymentRepository;
        this.journalRepository = journalRepository;
        this.entryRepository = entryRepository;
        this.accountRepository = accountRepository;
        this.runRepository = runRepository;
        this.discrepancyRepository = discrepancyRepository;
    }

    @Scheduled(cron = "${payflow.reconciliation.cron:0 */5 * * * *}")
    public void scheduledReconciliation() {
        runReconciliation("SYSTEM_SCHEDULER");
    }

    @Transactional
    public ReconciliationRunDto runReconciliation(String triggeredBy) {
        Instant now = Instant.now();
        UUID runId = UUID.randomUUID();
        List<Payment> payments = paymentRepository.findAll();
        List<ReconciliationDiscrepancy> discrepancies = new ArrayList<>();

        int matched = 0;
        long totalCapturedCents = 0L;
        long totalRefundedCents = 0L;

        for (Payment payment : payments) {
            boolean paymentOk = true;

            if (payment.getStatus() == PaymentStatus.CAPTURED || payment.getStatus() == PaymentStatus.REFUNDED) {
                totalCapturedCents += payment.getAmountCents();
                Optional<LedgerJournal> captureJournal = journalRepository.findByPaymentIdAndEventType(payment.getId(), "CAPTURE");
                if (captureJournal.isEmpty()) {
                    paymentOk = false;
                    discrepancies.add(new ReconciliationDiscrepancy(
                            UUID.randomUUID(), runId, payment.getId(),
                            "MISSING_CAPTURE_LEDGER_ENTRY",
                            payment.getAmountCents(), 0L,
                            "Payment " + payment.getPublicId() + " is " + payment.getStatus() + " but has no CAPTURE journal in ledger",
                            false
                    ));
                } else if (!isJournalBalancedForAmount(captureJournal.get().getId(), payment.getAmountCents())) {
                    paymentOk = false;
                    discrepancies.add(new ReconciliationDiscrepancy(
                            UUID.randomUUID(), runId, payment.getId(),
                            "UNBALANCED_CAPTURE_JOURNAL",
                            payment.getAmountCents(), 0L,
                            "Capture journal for " + payment.getPublicId() + " failed double-entry balance check",
                            false
                    ));
                }
            }

            if (payment.getStatus() == PaymentStatus.REFUNDED) {
                totalRefundedCents += payment.getAmountCents();
                Optional<LedgerJournal> refundJournal = journalRepository.findByPaymentIdAndEventType(payment.getId(), "REFUND");
                if (refundJournal.isEmpty()) {
                    paymentOk = false;
                    discrepancies.add(new ReconciliationDiscrepancy(
                            UUID.randomUUID(), runId, payment.getId(),
                            "MISSING_REFUND_LEDGER_ENTRY",
                            payment.getAmountCents(), 0L,
                            "Payment " + payment.getPublicId() + " is REFUNDED but has no REFUND journal in ledger",
                            false
                    ));
                } else if (!isJournalBalancedForAmount(refundJournal.get().getId(), payment.getAmountCents())) {
                    paymentOk = false;
                    discrepancies.add(new ReconciliationDiscrepancy(
                            UUID.randomUUID(), runId, payment.getId(),
                            "UNBALANCED_REFUND_JOURNAL",
                            payment.getAmountCents(), 0L,
                            "Refund journal for " + payment.getPublicId() + " failed double-entry balance check",
                            false
                    ));
                }
            }

            if (paymentOk) {
                matched++;
            }
        }

        long ledgerNetMerchantCents = accountRepository.findAll().stream()
                .filter(a -> a.getAccountType() == AccountType.LIABILITY)
                .mapToLong(a -> entryRepository.calculateNetBalanceForAccount(a.getId()))
                .sum();

        long expectedNetMerchantCents = totalCapturedCents - totalRefundedCents;
        if (ledgerNetMerchantCents != expectedNetMerchantCents) {
            discrepancies.add(new ReconciliationDiscrepancy(
                    UUID.randomUUID(), runId, null,
                    "AGGREGATE_LEDGER_MISMATCH",
                    expectedNetMerchantCents, ledgerNetMerchantCents,
                    String.format("Expected net merchant balance %d cents from payments, but ledger liability accounts sum to %d cents",
                            expectedNetMerchantCents, ledgerNetMerchantCents),
                    false
            ));
        }

        String status = discrepancies.isEmpty() ? "MATCHED" : "DISCREPANCY_FOUND";
        ReconciliationRun run = new ReconciliationRun(
                runId, now, triggeredBy, payments.size(), matched, discrepancies.size(),
                totalCapturedCents, totalRefundedCents, ledgerNetMerchantCents, status
        );
        runRepository.save(run);
        if (!discrepancies.isEmpty()) {
            discrepancyRepository.saveAll(discrepancies);
        }

        log.info("Reconciliation run {} completed by {} status={} checked={} matched={} discrepancies={}",
                runId, triggeredBy, status, payments.size(), matched, discrepancies.size());

        return toDto(run, discrepancies);
    }

    public List<ReconciliationRunDto> getReconciliationHistory() {
        return runRepository.findAllByOrderByRunAtDesc().stream()
                .limit(25)
                .map(run -> toDto(run, discrepancyRepository.findByRunId(run.getId())))
                .toList();
    }

    private boolean isJournalBalancedForAmount(UUID journalId, Long expectedAmountCents) {
        List<LedgerEntry> entries = entryRepository.findByJournalId(journalId);
        long debits = entries.stream()
                .filter(e -> e.getEntryType() == EntryType.DEBIT)
                .mapToLong(LedgerEntry::getAmountCents)
                .sum();
        long credits = entries.stream()
                .filter(e -> e.getEntryType() == EntryType.CREDIT)
                .mapToLong(LedgerEntry::getAmountCents)
                .sum();
        return debits == credits && debits == expectedAmountCents;
    }

    private ReconciliationRunDto toDto(ReconciliationRun run, List<ReconciliationDiscrepancy> discrepancies) {
        List<ReconciliationDiscrepancyDto> discrepancyDtos = discrepancies.stream()
                .map(d -> new ReconciliationDiscrepancyDto(
                        d.getId(), d.getPaymentId(), d.getIssueType(),
                        d.getExpectedCents(), d.getActualCents(), d.getDetails(), d.isResolved()))
                .toList();
        return new ReconciliationRunDto(
                run.getId(), run.getRunAt(), run.getTriggeredBy(),
                run.getTotalPaymentsChecked(), run.getMatchedCount(), run.getDiscrepancyCount(),
                run.getTotalCapturedCents(), run.getTotalRefundedCents(), run.getLedgerNetMerchantCents(),
                run.getStatus(), discrepancyDtos
        );
    }
}
