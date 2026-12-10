package com.autopass.modules.wallet;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.wallet.entity.Wallet;
import com.autopass.modules.wallet.entity.WalletTransaction;
import com.autopass.modules.wallet.enums.WalletStatus;
import com.autopass.modules.wallet.enums.WalletTransactionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WalletTest {

    private Wallet wallet;

    @BeforeEach
    void setUp() {
        wallet = new Wallet(new User("Maria", "maria@example.com", "hash", "52998224725", Role.DRIVER));
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private static ErrorCode codeOf(Throwable t) {
        return ((BusinessException) t).getCode();
    }

    @Test
    void newWalletStartsEmptyAndActive() {
        assertThat(wallet.getBalance()).isEqualByComparingTo("0.00");
        assertThat(wallet.isActive()).isTrue();
    }

    @Test
    void creditIncreasesBalanceAndDescribesTheChange() {
        WalletTransaction entry = wallet.credit(bd("20.00"), "Recarga", null);

        assertThat(wallet.getBalance()).isEqualByComparingTo("20.00");
        assertThat(entry.getType()).isEqualTo(WalletTransactionType.CREDIT);
        assertThat(entry.getBalanceBefore()).isEqualByComparingTo("0.00");
        assertThat(entry.getBalanceAfter()).isEqualByComparingTo("20.00");
    }

    @Test
    void debitDecreasesBalanceAndLinksTheCharge() {
        wallet.credit(bd("20.00"), "Recarga", null);

        WalletTransaction entry = wallet.debit(bd("18.50"), "Pedágio", 77L);

        assertThat(wallet.getBalance()).isEqualByComparingTo("1.50");
        assertThat(entry.getType()).isEqualTo(WalletTransactionType.DEBIT);
        assertThat(entry.getTransactionId()).isEqualTo(77L);
        assertThat(entry.getBalanceBefore()).isEqualByComparingTo("20.00");
        assertThat(entry.getBalanceAfter()).isEqualByComparingTo("1.50");
    }

    @Test
    void debitOfTheExactBalanceIsAllowedAndLeavesZero() {
        wallet.credit(bd("10.00"), "Recarga", null);

        wallet.debit(bd("10.00"), "Estacionamento", 1L);

        assertThat(wallet.getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void debitBeyondTheBalanceFailsAndKeepsTheBalance() {
        wallet.credit(bd("10.00"), "Recarga", null);

        assertThatThrownBy(() -> wallet.debit(bd("10.01"), "Pedágio", 1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.INSUFFICIENT_BALANCE));
        assertThat(wallet.getBalance()).isEqualByComparingTo("10.00");
    }

    @Test
    void rejectsZeroNegativeNullAndTooPreciseAmounts() {
        for (BigDecimal invalid : new BigDecimal[]{bd("0"), bd("-5.00"), null, bd("1.005")}) {
            assertThatThrownBy(() -> wallet.credit(invalid, "x", null))
                    .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.INVALID_AMOUNT));
        }
        assertThat(wallet.getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void acceptsAmountsWithTrailingZerosBeyondTwoPlaces() {
        wallet.credit(bd("5.500"), "Recarga", null);

        assertThat(wallet.getBalance()).isEqualByComparingTo("5.50");
    }

    @Test
    void blockedWalletRejectsCreditsAndDebits() {
        wallet.credit(bd("10.00"), "Recarga", null);
        ReflectionTestUtils.setField(wallet, "status", WalletStatus.BLOCKED);

        assertThatThrownBy(() -> wallet.debit(bd("1.00"), "x", 1L))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.WALLET_BLOCKED));
        assertThatThrownBy(() -> wallet.credit(bd("1.00"), "x", null))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.WALLET_BLOCKED));
    }
}
