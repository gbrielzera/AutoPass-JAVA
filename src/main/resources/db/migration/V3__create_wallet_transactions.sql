-- Append-only ledger of every balance change. transaction_id points to the charge that caused a
-- DEBIT (the transactions table and its foreign key arrive with the partner/charges phase).
CREATE TABLE wallet_transactions (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    wallet_id      BIGINT        NOT NULL,
    transaction_id BIGINT        NULL,
    type           VARCHAR(10)   NOT NULL,
    amount         DECIMAL(15,2) NOT NULL,
    balance_before DECIMAL(15,2) NOT NULL,
    balance_after  DECIMAL(15,2) NOT NULL,
    description    VARCHAR(255)  NOT NULL,
    created_at     DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_wallet_transactions_wallet FOREIGN KEY (wallet_id) REFERENCES wallets (id),
    CONSTRAINT ck_wallet_transactions_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_wallet_transactions_balance_non_negative CHECK (balance_before >= 0 AND balance_after >= 0),
    CONSTRAINT ck_wallet_transactions_type CHECK (type IN ('CREDIT', 'DEBIT')),
    CONSTRAINT ck_wallet_transactions_arithmetic CHECK (
        (type = 'CREDIT' AND balance_after = balance_before + amount)
        OR (type = 'DEBIT' AND balance_after = balance_before - amount)),
    INDEX idx_wallet_transactions_wallet (wallet_id, id),
    INDEX idx_wallet_transactions_transaction (transaction_id)
) ENGINE = InnoDB;

CREATE TRIGGER trg_wallet_transactions_no_update BEFORE UPDATE ON wallet_transactions
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'wallet_transactions rows are immutable';

CREATE TRIGGER trg_wallet_transactions_no_delete BEFORE DELETE ON wallet_transactions
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'wallet_transactions rows cannot be deleted';
