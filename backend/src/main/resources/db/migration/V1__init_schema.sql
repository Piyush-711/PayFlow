CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    role VARCHAR(32) NOT NULL,
    merchant_id VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE payments (
    id UUID PRIMARY KEY,
    public_id VARCHAR(64) NOT NULL UNIQUE,
    merchant_id VARCHAR(64) NOT NULL,
    customer_email VARCHAR(255) NOT NULL,
    customer_name VARCHAR(255) NOT NULL,
    amount_cents BIGINT NOT NULL CHECK (amount_cents > 0),
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(32) NOT NULL,
    payment_method_brand VARCHAR(32) NOT NULL,
    payment_method_last4 VARCHAR(4) NOT NULL,
    description VARCHAR(500),
    idempotency_key VARCHAR(128),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    authorized_at TIMESTAMP WITH TIME ZONE,
    captured_at TIMESTAMP WITH TIME ZONE,
    refunded_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE UNIQUE INDEX uq_payments_merchant_idempotency
    ON payments (merchant_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX idx_payments_merchant_status ON payments (merchant_id, status);
CREATE INDEX idx_payments_created_at ON payments (created_at DESC);

CREATE TABLE payment_state_transitions (
    id UUID PRIMARY KEY,
    payment_id UUID NOT NULL REFERENCES payments (id) ON DELETE CASCADE,
    from_status VARCHAR(32),
    to_status VARCHAR(32) NOT NULL,
    actor VARCHAR(255) NOT NULL,
    reason VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_transitions_payment_id ON payment_state_transitions (payment_id, created_at);

CREATE TABLE ledger_accounts (
    id UUID PRIMARY KEY,
    code VARCHAR(128) NOT NULL UNIQUE,
    merchant_id VARCHAR(64),
    account_type VARCHAR(32) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE ledger_journals (
    id UUID PRIMARY KEY,
    payment_id UUID NOT NULL REFERENCES payments (id) ON DELETE CASCADE,
    event_type VARCHAR(32) NOT NULL,
    description VARCHAR(500) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE UNIQUE INDEX uq_ledger_journals_payment_event
    ON ledger_journals (payment_id, event_type);

CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    journal_id UUID NOT NULL REFERENCES ledger_journals (id) ON DELETE CASCADE,
    account_id UUID NOT NULL REFERENCES ledger_accounts (id),
    payment_id UUID NOT NULL REFERENCES payments (id) ON DELETE CASCADE,
    entry_type VARCHAR(16) NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    amount_cents BIGINT NOT NULL CHECK (amount_cents > 0),
    currency VARCHAR(3) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_ledger_entries_account_id ON ledger_entries (account_id);
CREATE INDEX idx_ledger_entries_payment_id ON ledger_entries (payment_id);

CREATE TABLE kafka_event_logs (
    id UUID PRIMARY KEY,
    event_id VARCHAR(128) NOT NULL UNIQUE,
    payment_id UUID NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    topic VARCHAR(128) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    retry_count INT NOT NULL DEFAULT 0,
    last_error TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_kafka_event_logs_status ON kafka_event_logs (status, created_at DESC);

CREATE TABLE reconciliation_runs (
    id UUID PRIMARY KEY,
    run_at TIMESTAMP WITH TIME ZONE NOT NULL,
    triggered_by VARCHAR(255) NOT NULL,
    total_payments_checked INT NOT NULL,
    matched_count INT NOT NULL,
    discrepancy_count INT NOT NULL,
    total_captured_cents BIGINT NOT NULL,
    total_refunded_cents BIGINT NOT NULL,
    ledger_net_merchant_cents BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL
);

CREATE TABLE reconciliation_discrepancies (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES reconciliation_runs (id) ON DELETE CASCADE,
    payment_id UUID,
    issue_type VARCHAR(64) NOT NULL,
    expected_cents BIGINT NOT NULL,
    actual_cents BIGINT NOT NULL,
    details VARCHAR(1000) NOT NULL,
    resolved BOOLEAN NOT NULL DEFAULT FALSE
);
