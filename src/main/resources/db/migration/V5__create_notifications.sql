CREATE TABLE notifications (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    user_id        BIGINT       NOT NULL,
    transaction_id BIGINT       NOT NULL,
    type           VARCHAR(30)  NOT NULL,
    title          VARCHAR(120) NOT NULL,
    message        VARCHAR(255) NOT NULL,
    -- PENDING -> SENT, or FAILED (retried by a scheduled job up to a maximum number of attempts).
    status         VARCHAR(20)  NOT NULL,
    attempts       INT          NOT NULL DEFAULT 0,
    last_error     VARCHAR(255) NULL,
    created_at     DATETIME(6)  NOT NULL,
    sent_at        DATETIME(6)  NULL,
    read_at        DATETIME(6)  NULL,
    PRIMARY KEY (id),
    -- At most one notification of each type per charge: makes event handling idempotent.
    CONSTRAINT uk_notifications_transaction_type UNIQUE (transaction_id, type),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_notifications_transaction FOREIGN KEY (transaction_id) REFERENCES transactions (id),
    INDEX idx_notifications_user (user_id, id),
    INDEX idx_notifications_retry (status, created_at)
) ENGINE = InnoDB;
