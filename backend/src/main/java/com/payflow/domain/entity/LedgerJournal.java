package com.payflow.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_journals")
public class LedgerJournal {

    @Id
    private UUID id;

    @Column(name = "payment_id", nullable = false)
    private UUID paymentId;

    @Column(name = "event_type", nullable = false, length = 32)
    private String eventType;

    @Column(nullable = false, length = 500)
    private String description;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public LedgerJournal() {}

    public LedgerJournal(UUID id, UUID paymentId, String eventType, String description, Instant createdAt) {
        this.id = id;
        this.paymentId = paymentId;
        this.eventType = eventType;
        this.description = description;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getPaymentId() { return paymentId; }
    public String getEventType() { return eventType; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
}
