package com.payflow.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reconciliation_runs")
public class ReconciliationRun {

    @Id
    private UUID id;

    @Column(name = "run_at", nullable = false)
    private Instant runAt;

    @Column(name = "triggered_by", nullable = false)
    private String triggeredBy;

    @Column(name = "total_payments_checked", nullable = false)
    private int totalPaymentsChecked;

    @Column(name = "matched_count", nullable = false)
    private int matchedCount;

    @Column(name = "discrepancy_count", nullable = false)
    private int discrepancyCount;

    @Column(name = "total_captured_cents", nullable = false)
    private Long totalCapturedCents;

    @Column(name = "total_refunded_cents", nullable = false)
    private Long totalRefundedCents;

    @Column(name = "ledger_net_merchant_cents", nullable = false)
    private Long ledgerNetMerchantCents;

    @Column(nullable = false, length = 32)
    private String status;

    public ReconciliationRun() {}

    public ReconciliationRun(UUID id, Instant runAt, String triggeredBy, int totalPaymentsChecked,
                             int matchedCount, int discrepancyCount, Long totalCapturedCents,
                             Long totalRefundedCents, Long ledgerNetMerchantCents, String status) {
        this.id = id;
        this.runAt = runAt;
        this.triggeredBy = triggeredBy;
        this.totalPaymentsChecked = totalPaymentsChecked;
        this.matchedCount = matchedCount;
        this.discrepancyCount = discrepancyCount;
        this.totalCapturedCents = totalCapturedCents;
        this.totalRefundedCents = totalRefundedCents;
        this.ledgerNetMerchantCents = ledgerNetMerchantCents;
        this.status = status;
    }

    public UUID getId() { return id; }
    public Instant getRunAt() { return runAt; }
    public String getTriggeredBy() { return triggeredBy; }
    public int getTotalPaymentsChecked() { return totalPaymentsChecked; }
    public int getMatchedCount() { return matchedCount; }
    public int getDiscrepancyCount() { return discrepancyCount; }
    public Long getTotalCapturedCents() { return totalCapturedCents; }
    public Long getTotalRefundedCents() { return totalRefundedCents; }
    public Long getLedgerNetMerchantCents() { return ledgerNetMerchantCents; }
    public String getStatus() { return status; }
}
