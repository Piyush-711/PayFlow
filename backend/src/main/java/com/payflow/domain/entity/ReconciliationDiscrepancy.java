package com.payflow.domain.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "reconciliation_discrepancies")
public class ReconciliationDiscrepancy {

    @Id
    private UUID id;

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "issue_type", nullable = false, length = 64)
    private String issueType;

    @Column(name = "expected_cents", nullable = false)
    private Long expectedCents;

    @Column(name = "actual_cents", nullable = false)
    private Long actualCents;

    @Column(nullable = false, length = 1000)
    private String details;

    @Column(nullable = false)
    private boolean resolved;

    public ReconciliationDiscrepancy() {}

    public ReconciliationDiscrepancy(UUID id, UUID runId, UUID paymentId, String issueType,
                                     Long expectedCents, Long actualCents, String details, boolean resolved) {
        this.id = id;
        this.runId = runId;
        this.paymentId = paymentId;
        this.issueType = issueType;
        this.expectedCents = expectedCents;
        this.actualCents = actualCents;
        this.details = details;
        this.resolved = resolved;
    }

    public UUID getId() { return id; }
    public UUID getRunId() { return runId; }
    public UUID getPaymentId() { return paymentId; }
    public String getIssueType() { return issueType; }
    public Long getExpectedCents() { return expectedCents; }
    public Long getActualCents() { return actualCents; }
    public String getDetails() { return details; }
    public boolean isResolved() { return resolved; }
}
