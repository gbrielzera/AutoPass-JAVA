package com.autopass.modules.wallet;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.user.service.UserService;
import com.autopass.modules.wallet.dto.WalletTransactionResponse;
import com.autopass.modules.wallet.entity.Wallet;
import com.autopass.modules.wallet.entity.WalletTransaction;
import com.autopass.modules.wallet.enums.WalletTransactionType;
import com.autopass.modules.wallet.repository.WalletRepository;
import com.autopass.modules.wallet.repository.WalletTransactionRepository;
import com.autopass.modules.wallet.service.WalletService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {

    @Mock WalletRepository wallets;
    @Mock WalletTransactionRepository ledger;
    @Mock UserService userService;
    @InjectMocks WalletService service;

    private Wallet wallet;

    @BeforeEach
    void setUp() {
        wallet = new Wallet(new User("Maria", "maria@example.com", "hash", "52998224725", Role.DRIVER));
    }

    @Test
    void topUpLocksTheWalletCreditsItAndRecordsTheLedgerLine() {
        when(wallets.findByUserIdForUpdate(1L)).thenReturn(Optional.of(wallet));
        when(ledger.save(any(WalletTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        WalletTransactionResponse response = service.topUp(1L, new BigDecimal("20.00"));

        assertThat(wallet.getBalance()).isEqualByComparingTo("20.00");
        assertThat(response.type()).isEqualTo(WalletTransactionType.CREDIT);
        assertThat(response.description()).contains("simulada");
        verify(userService).getActiveUser(1L);
    }

    @Test
    void debitWithInsufficientBalanceRecordsNothing() {
        when(wallets.findByIdForUpdate(5L)).thenReturn(Optional.of(wallet));

        assertThatThrownBy(() -> service.debit(5L, new BigDecimal("1.00"), "Pedágio", 9L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(ErrorCode.INSUFFICIENT_BALANCE);
        verify(ledger, never()).save(any());
    }

    @Test
    void debitOfMissingWalletIsNotFound() {
        when(wallets.findByIdForUpdate(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.debit(5L, new BigDecimal("1.00"), "Pedágio", 9L))
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }
}
