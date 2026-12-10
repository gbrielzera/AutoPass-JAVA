package com.autopass.modules.wallet.entity;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.wallet.enums.WalletStatus;
import com.autopass.modules.wallet.enums.WalletTransactionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

@Entity
@Table(name = "wallets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Wallet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WalletStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Wallet(User user) {
        this.user = user;
        this.balance = BigDecimal.ZERO.setScale(2);
        this.status = WalletStatus.ACTIVE;
    }

    /**
     * Adds funds and returns the ledger line describing the change. The caller must persist the
     * returned line in the same database transaction that holds the lock on this wallet.
     */
    public WalletTransaction credit(BigDecimal amount, String description, Long transactionId) {
        BigDecimal value = requireValidAmount(amount);
        requireActive();
        BigDecimal before = this.balance;
        this.balance = before.add(value);
        return new WalletTransaction(this, transactionId, WalletTransactionType.CREDIT, value, before,
                this.balance, description);
    }

    /**
     * Removes funds (never below zero) and returns the ledger line describing the change.
     */
    public WalletTransaction debit(BigDecimal amount, String description, Long transactionId) {
        BigDecimal value = requireValidAmount(amount);
        requireActive();
        if (this.balance.compareTo(value) < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }
        BigDecimal before = this.balance;
        this.balance = before.subtract(value);
        return new WalletTransaction(this, transactionId, WalletTransactionType.DEBIT, value, before,
                this.balance, description);
    }

    public boolean isActive() {
        return status == WalletStatus.ACTIVE;
    }

    /** Lets callers decide (and record a rejection) without using exceptions for a normal outcome. */
    public boolean canCover(BigDecimal amount) {
        return balance.compareTo(amount) >= 0;
    }

    private void requireActive() {
        if (!isActive()) {
            throw new BusinessException(ErrorCode.WALLET_BLOCKED);
        }
    }

    /** Monetary values must be positive and carry at most two decimal places. */
    private static BigDecimal requireValidAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(ErrorCode.INVALID_AMOUNT);
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
