CREATE TABLE partners (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    name               VARCHAR(120) NOT NULL,
    document           VARCHAR(14)  NOT NULL,
    partner_type       VARCHAR(20)  NOT NULL,
    client_id          VARCHAR(40)  NOT NULL,
    -- BCrypt hash of the OAuth2 client secret; NULL once the credentials are revoked.
    client_secret_hash VARCHAR(100) NULL,
    -- Bumped on every (re)issue/revocation; access tokens carry it so old tokens die immediately.
    credential_version INT          NOT NULL DEFAULT 0,
    status             VARCHAR(20)  NOT NULL,
    created_at         DATETIME(6)  NOT NULL,
    updated_at         DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_partners_document UNIQUE (document),
    CONSTRAINT uk_partners_client_id UNIQUE (client_id)
) ENGINE = InnoDB;

CREATE TABLE transactions (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    external_reference VARCHAR(80)   NOT NULL,
    idempotency_key    VARCHAR(80)   NOT NULL,
    -- SHA-256 of the normalized request body, to detect a reused key with different content.
    request_hash       VARCHAR(64)   NOT NULL,
    partner_id         BIGINT        NOT NULL,
    tag_id             BIGINT        NULL,
    tag_code           VARCHAR(40)   NOT NULL,
    wallet_id          BIGINT        NULL,
    amount             DECIMAL(15,2) NOT NULL,
    description        VARCHAR(255)  NULL,
    status             VARCHAR(20)   NOT NULL,
    rejection_reason   VARCHAR(30)   NULL,
    created_at         DATETIME(6)   NOT NULL,
    processed_at       DATETIME(6)   NULL,
    -- Same trick as tags: the reference only while APPROVED, so a UNIQUE index guarantees that a
    -- reference (e.g. one toll passage) is charged at most once per partner, while rejected
    -- attempts can still be retried with the same reference.
    approved_external_ref VARCHAR(80) GENERATED ALWAYS AS (CASE WHEN status = 'APPROVED' THEN external_reference END) STORED,
    PRIMARY KEY (id),
    CONSTRAINT uk_transactions_partner_idempotency UNIQUE (partner_id, idempotency_key),
    CONSTRAINT uk_transactions_one_approval_per_reference UNIQUE (partner_id, approved_external_ref),
    CONSTRAINT fk_transactions_partner FOREIGN KEY (partner_id) REFERENCES partners (id),
    CONSTRAINT fk_transactions_tag FOREIGN KEY (tag_id) REFERENCES tags (id),
    CONSTRAINT fk_transactions_wallet FOREIGN KEY (wallet_id) REFERENCES wallets (id),
    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0),
    INDEX idx_transactions_wallet (wallet_id, id),
    INDEX idx_transactions_partner (partner_id, id),
    INDEX idx_transactions_created (created_at)
) ENGINE = InnoDB;

ALTER TABLE wallet_transactions
    ADD CONSTRAINT fk_wallet_transactions_transaction FOREIGN KEY (transaction_id) REFERENCES transactions (id);
