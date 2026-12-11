package com.autopass.modules.notification.repository;

import com.autopass.modules.notification.entity.Notification;
import com.autopass.modules.notification.enums.NotificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    @Query("""
            select n from Notification n
            where n.userId = :userId and (:unreadOnly = false or n.readAt is null)
            order by n.id desc
            """)
    Page<Notification> findForUser(@Param("userId") Long userId, @Param("unreadOnly") boolean unreadOnly,
                                   Pageable pageable);

    /**
     * Notifications worth another delivery attempt: failed ones, and pending ones old enough that
     * their original async handler has surely finished or died.
     */
    @Query("""
            select n.id from Notification n
            where n.attempts < :maxAttempts
              and (n.status = :failed or (n.status = :pending and n.createdAt < :pendingBefore))
            order by n.id
            """)
    List<Long> findRetryableIds(@Param("maxAttempts") int maxAttempts,
                                @Param("failed") NotificationStatus failed,
                                @Param("pending") NotificationStatus pending,
                                @Param("pendingBefore") Instant pendingBefore, Pageable pageable);
}
