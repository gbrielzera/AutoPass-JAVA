package com.autopass.modules.transaction.entity;

import com.autopass.modules.partner.entity.Partner;
import com.autopass.modules.tag.entity.Tag;
import com.autopass.modules.transaction.enums.RejectionReason;
import com.autopass.modules.transaction.enums.TransactionStatus;
import com.autopass.modules.wallet.entity.Wallet;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One charge attempt made by a partner. Approved and rejected attempts are both persisted.
 */
@Entity
@Table(name = "transactions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "external_reference", nullable = false, length = 80, updatable = false)
    private String externalReference;

    @Column(name = "idempotency_key", nullable = false, length = 80, updatable = false)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64, updatable = false)
    private String requestHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "partner_id", nullable = false, updatable = false)
    private Partner partner;

    /** Null when the submitted tag code does not exist. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tag_id", updatable = false)
    private Tag tag;

    @Column(name = "tag_code", nullable = false, length = 40, updatable = false)
    private String tagCode;

    /** Null when no wallet could be resolved (unknown tag). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "wallet_id", updatable = false)
    private Wallet wallet;

    @Column(nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(length = 255, updatable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "rejection_reason", length = 30)
    private RejectionReason rejectionReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    public Transaction(Partner partner, String idempotencyKey, String requestHash, String externalReference,
                       String tagCode, BigDecimal amount, String description) {
        this.partner = partner;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.externalReference = externalReference;
        this.tagCode = tagCode;
        this.amount = amount;
        this.description = description;
        this.status = TransactionStatus.PENDING;
    }

    public void resolve(Tag tag, Wallet wallet) {
        // Only called before the first insert; the columns are not updatable afterwards.
        this.tag = tag;
        this.wallet = wallet;
    }

    public void approve() {
        this.status = TransactionStatus.APPROVED;
        this.processedAt = Instant.now();
    }

    public void reject(RejectionReason reason) {
        this.status = TransactionStatus.REJECTED;
        this.rejectionReason = reason;
        this.processedAt = Instant.now();
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
