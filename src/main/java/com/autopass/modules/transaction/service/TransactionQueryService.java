package com.autopass.modules.transaction.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.common.response.PageResponse;
import com.autopass.modules.transaction.dto.TransactionResponse;
import com.autopass.modules.transaction.entity.Transaction;
import com.autopass.modules.transaction.enums.TransactionStatus;
import com.autopass.modules.transaction.repository.TransactionRepository;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.wallet.entity.Wallet;
import com.autopass.modules.wallet.repository.WalletRepository;
import com.autopass.security.CurrentUser;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Read side of the charges. What a caller sees depends on who they are:
 * partners their own charges, drivers the charges against their wallet, admins everything.
 */
@Service
public class TransactionQueryService {

    private final TransactionRepository transactions;
    private final WalletRepository wallets;

    public TransactionQueryService(TransactionRepository transactions, WalletRepository wallets) {
        this.transactions = transactions;
        this.wallets = wallets;
    }

    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> search(CurrentUser caller, Long partnerIdFilter,
                                                    TransactionStatus status, LocalDate from, LocalDate to,
                                                    Pageable pageable) {
        Long partnerId = null;
        Long walletId = null;
        switch (caller.role()) {
            case PARTNER -> partnerId = caller.id();            // filters from the client are ignored
            case DRIVER -> walletId = walletOf(caller.id());
            case ADMIN -> partnerId = partnerIdFilter;
        }
        Instant fromInstant = from == null ? null : from.atStartOfDay(ZoneOffset.UTC).toInstant();
        // 'to' is inclusive for the caller, so the query uses the start of the next day as an exclusive bound.
        Instant toInstant = to == null ? null : to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        return PageResponse.of(transactions.search(partnerId, walletId, status, fromInstant, toInstant, pageable),
                TransactionResponse::from);
    }

    @Transactional(readOnly = true)
    public TransactionResponse get(CurrentUser caller, Long id) {
        Transaction transaction = transactions.findById(id).orElseThrow(TransactionQueryService::notFound);
        boolean allowed = switch (caller.role()) {
            case ADMIN -> true;
            case PARTNER -> transaction.getPartner().getId().equals(caller.id());
            case DRIVER -> transaction.getWallet() != null
                    && transaction.getWallet().getId().equals(walletOf(caller.id()));
        };
        if (!allowed) {
            throw notFound();   // someone else's charge is indistinguishable from a missing one
        }
        return TransactionResponse.from(transaction);
    }

    private Long walletOf(Long userId) {
        return wallets.findByUserId(userId).map(Wallet::getId).orElse(-1L);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Transação não encontrada.");
    }
}
