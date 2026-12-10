package com.autopass.modules.transaction.repository;

import com.autopass.modules.transaction.entity.Transaction;
import com.autopass.modules.transaction.enums.TransactionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Optional<Transaction> findByPartnerIdAndIdempotencyKey(Long partnerId, String idempotencyKey);

    boolean existsByPartnerIdAndExternalReferenceAndStatus(Long partnerId, String externalReference,
                                                           TransactionStatus status);

    /** Optional filters; a null parameter means "do not filter by this". Newest first. */
    @Query("""
            select t from Transaction t join fetch t.partner
            where (:partnerId is null or t.partner.id = :partnerId)
              and (:walletId is null or t.wallet.id = :walletId)
              and (:status is null or t.status = :status)
              and (:from is null or t.createdAt >= :from)
              and (:to is null or t.createdAt < :to)
            order by t.id desc
            """)
    Page<Transaction> search(@Param("partnerId") Long partnerId, @Param("walletId") Long walletId,
                             @Param("status") TransactionStatus status, @Param("from") Instant from,
                             @Param("to") Instant to, Pageable pageable);
}
