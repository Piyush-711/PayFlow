package com.payflow.domain.entity;

import com.payflow.domain.enums.AccountType;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_accounts")
public class LedgerAccount {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 128)
    private String code;

    @Column(name = "merchant_id", length = 64)
    private String merchantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 32)
    private AccountType accountType;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public LedgerAccount() {}

    public LedgerAccount(UUID id, String code, String merchantId, AccountType accountType, String currency, Instant createdAt) {
        this.id = id;
        this.code = code;
        this.merchantId = merchantId;
        this.accountType = accountType;
        this.currency = currency;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getMerchantId() { return merchantId; }
    public AccountType getAccountType() { return accountType; }
    public String getCurrency() { return currency; }
    public Instant getCreatedAt() { return createdAt; }
}
