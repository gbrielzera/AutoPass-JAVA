package com.autopass.modules.transaction.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.partner.entity.Partner;
import com.autopass.modules.partner.repository.PartnerRepository;
import com.autopass.modules.tag.entity.Tag;
import com.autopass.modules.tag.enums.TagStatus;
import com.autopass.modules.tag.repository.TagRepository;
import com.autopass.modules.transaction.dto.ChargeRequest;
import com.autopass.modules.transaction.dto.ChargeResult;
import com.autopass.modules.transaction.dto.TransactionResponse;
import com.autopass.modules.transaction.entity.Transaction;
import com.autopass.modules.transaction.enums.RejectionReason;
import com.autopass.modules.transaction.enums.TransactionStatus;
import com.autopass.modules.transaction.repository.TransactionRepository;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.vehicle.entity.Vehicle;
import com.autopass.modules.wallet.entity.Wallet;
import com.autopass.modules.wallet.repository.WalletRepository;
import com.autopass.modules.wallet.service.WalletService;
import com.autopass.modules.transaction.event.ChargeProcessedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Decides and records a charge inside a single database transaction: the transaction row, the
 * wallet debit and the ledger line are committed together or not at all.
 * <p>
 * Business refusals (unknown/blocked tag, no balance...) are <em>not</em> exceptions: they are
 * recorded as REJECTED transactions and committed, so every attempt leaves a trace.
 */
@Service
public class ChargeProcessor {

    private final PartnerRepository partners;
    private final TagRepository tags;
    private final WalletRepository wallets;
    private final TransactionRepository transactions;
    private final WalletService walletService;
    private final ApplicationEventPublisher events;

    public ChargeProcessor(PartnerRepository partners, TagRepository tags, WalletRepository wallets,
                           TransactionRepository transactions, WalletService walletService,
                           ApplicationEventPublisher events) {
        this.events = events;
        this.partners = partners;
        this.tags = tags;
        this.wallets = wallets;
        this.transactions = transactions;
        this.walletService = walletService;
    }

    @Transactional
    public ChargeResult process(Long partnerId, String idempotencyKey, ChargeRequest request) {
        Partner partner = partners.findById(partnerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CLIENT));
        if (!partner.isActive()) {
            throw new BusinessException(ErrorCode.PARTNER_INACTIVE);
        }

        String hash = fingerprint(request);

        // 1. Idempotency: same key + same content -> original answer; same key + other content -> refuse.
        Optional<Transaction> previous = transactions.findByPartnerIdAndIdempotencyKey(partnerId, idempotencyKey);
        if (previous.isPresent()) {
            return replay(previous.get(), hash);
        }
        // An approved reference is never charged twice, even under a different idempotency key.
        if (transactions.existsByPartnerIdAndExternalReferenceAndStatus(
                partnerId, request.normalizedReference(), TransactionStatus.APPROVED)) {
            throw new BusinessException(ErrorCode.DUPLICATE_REFERENCE);
        }

        // 2. Resolve tag -> vehicle -> owner -> wallet id (reads only).
        Tag tag = tags.findByCodeWithOwner(request.normalizedTagCode()).orElse(null);
        Long walletId = null;
        Long ownerId = null;
        RejectionReason rejection = null;
        if (tag == null) {
            rejection = RejectionReason.TAG_NOT_FOUND;
        } else {
            Vehicle vehicle = tag.getVehicle();
            User owner = vehicle.getOwner();
            ownerId = owner.getId();
            walletId = wallets.findIdByUserId(owner.getId()).orElseThrow(
                    () -> new IllegalStateException("User " + owner.getId() + " has no wallet"));
            rejection = checkEligibility(tag, vehicle, owner);
        }

        // 3. Take the wallet row lock BEFORE inserting the transaction. Inserting first would make
        //    the foreign-key check take a shared lock on the wallet row, and two concurrent charges
        //    would then deadlock trying to upgrade it to the exclusive lock. The wallet is loaded
        //    only now, under the lock, so its balance is never stale.
        Wallet locked = rejection == null ? walletService.lockForUpdate(walletId) : null;

        // 4. Persist the attempt: the unique (partner, key) index makes concurrent duplicates fail
        //    here, before any money moves.
        Transaction transaction = new Transaction(partner, idempotencyKey, hash, request.normalizedReference(),
                request.normalizedTagCode(), request.normalizedAmount(), emptyToNull(request.normalizedDescription()));
        Wallet walletRef = locked != null ? locked : (walletId == null ? null : wallets.getReferenceById(walletId));
        transaction.resolve(tag, walletRef);
        transaction = transactions.save(transaction);

        if (rejection != null) {
            transaction.reject(rejection);
            return decided(transaction, partner, ownerId);
        }

        // 5. Decide against the locked balance and debit.
        BigDecimal amount = request.normalizedAmount();
        if (!locked.isActive()) {
            transaction.reject(RejectionReason.WALLET_BLOCKED);
        } else if (!locked.canCover(amount)) {
            transaction.reject(RejectionReason.INSUFFICIENT_BALANCE);
        } else {
            walletService.recordDebit(locked, amount, debitDescription(partner, request), transaction.getId());
            transaction.approve();
        }
        return decided(transaction, partner, ownerId);
    }

    /**
     * Announces a freshly decided charge. Listeners are bound to AFTER_COMMIT, so nothing happens
     * if this transaction rolls back. Charges for an unknown tag have no owner to notify.
     */
    private ChargeResult decided(Transaction transaction, Partner partner, Long ownerId) {
        if (ownerId != null) {
            events.publishEvent(new ChargeProcessedEvent(transaction.getId(), ownerId, transaction.getStatus(),
                    transaction.getRejectionReason(), transaction.getAmount(), partner.getName()));
        }
        return new ChargeResult(TransactionResponse.from(transaction), false);
    }

    /**
     * Called after a concurrent request with the same key won the race (unique-index violation).
     * By now the winner has committed, so its result can be returned.
     */
    @Transactional(readOnly = true)
    public ChargeResult resolveAfterRace(Long partnerId, String idempotencyKey, ChargeRequest request) {
        Optional<Transaction> previous = transactions.findByPartnerIdAndIdempotencyKey(partnerId, idempotencyKey);
        if (previous.isPresent()) {
            return replay(previous.get(), fingerprint(request));
        }
        // Not our key: another request approved the same external reference first.
        throw new BusinessException(ErrorCode.DUPLICATE_REFERENCE);
    }

    private static ChargeResult replay(Transaction existing, String hash) {
        if (!existing.getRequestHash().equals(hash)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        return new ChargeResult(TransactionResponse.from(existing), true);
    }

    private static RejectionReason checkEligibility(Tag tag, Vehicle vehicle, User owner) {
        if (tag.getStatus() == TagStatus.BLOCKED) {
            return RejectionReason.TAG_BLOCKED;
        }
        if (tag.getStatus() != TagStatus.ACTIVE) {
            return RejectionReason.TAG_INACTIVE;
        }
        if (!vehicle.isActive()) {
            return RejectionReason.VEHICLE_INACTIVE;
        }
        if (!owner.isActive()) {
            return RejectionReason.OWNER_INACTIVE;
        }
        return null;
    }

    private static String debitDescription(Partner partner, ChargeRequest request) {
        String text = "Cobrança " + partner.getName() + " - " + request.normalizedReference();
        return text.length() > 255 ? text.substring(0, 255) : text;
    }

    private static String emptyToNull(String value) {
        return value.isEmpty() ? null : value;
    }

    /** SHA-256 over the normalized content, so equivalent requests hash the same. */
    static String fingerprint(ChargeRequest request) {
        String canonical = String.join("\u001f", request.normalizedTagCode(),
                request.normalizedAmount().toPlainString(), request.normalizedDescription(),
                request.normalizedReference());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
