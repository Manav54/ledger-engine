CREATE TABLE accounts (
                          id              UUID PRIMARY KEY,
                          owner_name      VARCHAR(100) NOT NULL,
                          currency        VARCHAR(3) NOT NULL DEFAULT 'INR',
                          balance         BIGINT NOT NULL DEFAULT 0 CHECK (balance >= 0),
                          version         BIGINT NOT NULL DEFAULT 0, -- For optimistic locking fallback
                          created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                          updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE transactions (
                              id                  UUID PRIMARY KEY,
                              idempotency_key     VARCHAR(128) NOT NULL UNIQUE,
                              source_account_id   UUID NOT NULL REFERENCES accounts(id),
                              target_account_id   UUID NOT NULL REFERENCES accounts(id),
                              amount              BIGINT NOT NULL CHECK (amount > 0),
                              currency            VARCHAR(3) NOT NULL DEFAULT 'INR',
                              status              VARCHAR(20) NOT NULL, -- PENDING, COMPLETED, FAILED
                              created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                              CONSTRAINT chk_different_accounts CHECK (source_account_id <> target_account_id)
);

CREATE TABLE ledger_entries (
                                id              UUID PRIMARY KEY,
                                transaction_id  UUID NOT NULL REFERENCES transactions(id),
                                account_id      UUID NOT NULL REFERENCES accounts(id),
                                entry_type      VARCHAR(10) NOT NULL, -- DEBIT, CREDIT
                                amount          BIGINT NOT NULL CHECK (amount > 0),
                                created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ledger_account_created ON ledger_entries(account_id, created_at DESC);
CREATE INDEX idx_ledger_transaction ON ledger_entries(transaction_id);

CREATE TABLE idempotency_records (
                                     idempotency_key VARCHAR(128) PRIMARY KEY,
                                     request_hash    VARCHAR(64) NOT NULL, -- SHA-256 of payload to catch mismatched retries
                                     response_code   INT,
                                     response_body   JSONB,
                                     status          VARCHAR(20) NOT NULL, -- IN_PROGRESS, COMPLETED
                                     created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                     expires_at      TIMESTAMPTZ NOT NULL
);

CREATE TABLE outbox_events (
                               id              UUID PRIMARY KEY,
                               aggregate_type  VARCHAR(50) NOT NULL, -- e.g., "TRANSACTION"
                               aggregate_id    UUID NOT NULL,
                               event_type      VARCHAR(50) NOT NULL, -- e.g., "TRANSFER_COMPLETED"
                               payload         JSONB NOT NULL,
                               status          VARCHAR(20) NOT NULL DEFAULT 'PENDING', -- PENDING, PROCESSED, FAILED
                               retry_count     INT NOT NULL DEFAULT 0,
                               created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                               processed_at    TIMESTAMPTZ
);

CREATE INDEX idx_outbox_status_created ON outbox_events(status, created_at)
    WHERE status = 'PENDING';