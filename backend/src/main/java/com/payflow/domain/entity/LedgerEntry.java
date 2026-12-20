package com.payflow.domain.entity;

import com.payflow.domain.enums.EntryType;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    private UUID id;

    @Column(name = "journal_id", nullable = false)
    private UUID journalId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "payment_id", nullable = false)
    private UUID paymentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 16)
    private EntryType entryType;

    @Column(name = "amount_cents", nullable = false)
    private Long amountCents;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public LedgerEntry() {}

    public LedgerEntry(UUID id, UUID journalId, UUID accountId, UUID paymentId, EntryType entryType,
                       Long amountCents, String currency, Instant createdAt) {
        this.id = id;
        this.journalId = journalId;
        this.accountId = accountId;
        this.paymentId = paymentId;
        this.entryType = entryType;
        this.amountCents = amountCents;
        this.currency = currency;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getJournalId() { return journalId; }
    public UUID getAccountId() { return accountId; }
    public UUID getPaymentId() { return paymentId; }
    public EntryType getEntryType() { return entryType; }
    public Long getAmountCents() { return amountCents; }
    public String getCurrency() { return currency; }
    public Instant getCreatedAt() { return createdAt; }
}
