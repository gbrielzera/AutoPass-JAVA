package com.autopass.modules.wallet.dto;

import com.autopass.modules.wallet.entity.Wallet;
import com.autopass.modules.wallet.enums.WalletStatus;

import java.math.BigDecimal;

public record WalletResponse(Long id, BigDecimal balance, WalletStatus status) {

    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(wallet.getId(), wallet.getBalance(), wallet.getStatus());
    }
}
