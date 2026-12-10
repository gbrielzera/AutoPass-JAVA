package com.autopass.modules.wallet.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.common.response.PageResponse;
import com.autopass.modules.user.service.UserService;
import com.autopass.modules.wallet.dto.WalletResponse;
import com.autopass.modules.wallet.dto.WalletTransactionResponse;
import com.autopass.modules.wallet.entity.Wallet;
import com.autopass.modules.wallet.entity.WalletTransaction;
import com.autopass.modules.wallet.repository.WalletRepository;
import com.autopass.modules.wallet.repository.WalletTransactionRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class WalletService {

    static final String SIMULATED_TOP_UP_DESCRIPTION = "Recarga simulada (fictícia)";

    private final WalletRepository wallets;
    private final WalletTransactionRepository ledger;
    private final UserService userService;

    public WalletService(WalletRepository wallets, WalletTransactionRepository ledger, UserService userService) {
        this.wallets = wallets;
        this.ledger = ledger;
        this.userService = userService;
    }

    @Transactional(readOnly = true)
    public WalletResponse getWallet(Long userId) {
        userService.getActiveUser(userId);
        return WalletResponse.from(wallets.findByUserId(userId).orElseThrow(WalletService::walletNotFound));
    }

    @Transactional(readOnly = true)
    public PageResponse<WalletTransactionResponse> history(Long userId, Pageable pageable) {
        userService.getActiveUser(userId);
        Wallet wallet = wallets.findByUserId(userId).orElseThrow(WalletService::walletNotFound);
        return PageResponse.of(ledger.findByWalletIdOrderByIdDesc(wallet.getId(), pageable),
                WalletTransactionResponse::from);
    }

    /**
     * Simulated top-up. The wallet row is locked for the whole transaction, so the balance change
     * and its ledger line are committed (or rolled back) together.
     */
    @Transactional
    public WalletTransactionResponse topUp(Long userId, BigDecimal amount) {
        userService.getActiveUser(userId);
        Wallet wallet = wallets.findByUserIdForUpdate(userId).orElseThrow(WalletService::walletNotFound);
        WalletTransaction entry = wallet.credit(amount, SIMULATED_TOP_UP_DESCRIPTION, null);
        return WalletTransactionResponse.from(ledger.save(entry));
    }

    /**
     * Debits a wallet. The row lock is taken <em>before</em> the balance is read, so two concurrent
     * debits can never both pass the balance check against the same stale value.
     * Used by the charge flow; joins the caller's transaction when there is one.
     */
    @Transactional
    public WalletTransaction debit(Long walletId, BigDecimal amount, String description, Long chargeId) {
        return recordDebit(lockForUpdate(walletId), amount, description, chargeId);
    }

    /**
     * Takes the row lock and returns the wallet with its current balance. Callers that need to
     * decide before debiting (the charge flow records rejections instead of failing) use this and
     * then {@link #recordDebit}; the lock is held until their transaction ends.
     */
    @Transactional
    public Wallet lockForUpdate(Long walletId) {
        return wallets.findByIdForUpdate(walletId).orElseThrow(WalletService::walletNotFound);
    }

    /** Applies a debit to a wallet previously locked with {@link #lockForUpdate}. */
    @Transactional
    public WalletTransaction recordDebit(Wallet lockedWallet, BigDecimal amount, String description, Long chargeId) {
        return ledger.save(lockedWallet.debit(amount, description, chargeId));
    }

    private static BusinessException walletNotFound() {
        return new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Carteira não encontrada.");
    }
}
