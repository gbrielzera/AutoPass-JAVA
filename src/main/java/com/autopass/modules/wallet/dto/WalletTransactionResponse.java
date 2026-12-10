package com.autopass.modules.wallet.dto;

import com.autopass.modules.wallet.entity.WalletTransaction;
import com.autopass.modules.wallet.enums.WalletTransactionType;

import java.math.BigDecimal;
import java.time.Instant;

public record WalletTransactionResponse(Long id, WalletTransactionType type, BigDecimal amount,
                                        BigDecimal balanceBefore, BigDecimal balanceAfter,
                                        String description, Long transactionId, Instant createdAt) {

    public static WalletTransactionResponse from(WalletTransaction t) {
        return new WalletTransactionResponse(t.getId(), t.getType(), t.getAmount(), t.getBalanceBefore(),
                t.getBalanceAfter(), t.getDescription(), t.getTransactionId(), t.getCreatedAt());
    }
}
