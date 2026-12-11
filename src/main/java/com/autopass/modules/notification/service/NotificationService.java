package com.autopass.modules.notification.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.common.response.PageResponse;
import com.autopass.modules.notification.dto.NotificationResponse;
import com.autopass.modules.notification.entity.Notification;
import com.autopass.modules.notification.enums.NotificationStatus;
import com.autopass.modules.notification.enums.NotificationType;
import com.autopass.modules.notification.repository.NotificationRepository;
import com.autopass.modules.transaction.enums.TransactionStatus;
import com.autopass.modules.transaction.event.ChargeProcessedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final int RETRY_BATCH = 50;

    private final NotificationRepository notifications;
    private final NotificationSender sender;
    private final int maxAttempts;
    private final Duration pendingGrace;

    public NotificationService(NotificationRepository notifications, NotificationSender sender,
                               @Value("${autopass.notifications.max-attempts:3}") int maxAttempts,
                               @Value("${autopass.notifications.pending-grace:PT1M}") Duration pendingGrace) {
        this.notifications = notifications;
        this.sender = sender;
        this.maxAttempts = maxAttempts;
        this.pendingGrace = pendingGrace;
    }

    /**
     * Stores the notification for a processed charge and returns its id. A second notification of
     * the same type for the same charge violates the unique index (callers treat that as "done").
     */
    @Transactional
    public Long create(ChargeProcessedEvent event) {
        NotificationType type = event.status() == TransactionStatus.APPROVED
                ? NotificationType.CHARGE_APPROVED : NotificationType.CHARGE_REJECTED;
        Notification notification = new Notification(event.userId(), event.transactionId(), type,
                type == NotificationType.CHARGE_APPROVED ? "Cobrança aprovada" : "Cobrança recusada",
                messageFor(event));
        return notifications.saveAndFlush(notification).getId();
    }

    /**
     * One delivery attempt. A delivery failure is recorded on the notification (so it can be
     * retried), never propagated: the charge it describes is long committed.
     */
    @Transactional
    public void deliver(Long notificationId) {
        Notification notification = notifications.findById(notificationId).orElse(null);
        if (notification == null || notification.getStatus() == NotificationStatus.SENT) {
            return;
        }
        try {
            sender.send(notification);
            notification.markSent();
        } catch (RuntimeException e) {
            log.warn("Delivery of notification {} failed (attempt {}): {}", notificationId,
                    notification.getAttempts() + 1, e.toString());
            notification.markFailed(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
    }

    /** Re-attempts failed (and abandoned pending) notifications; returns how many were attempted. */
    public int retryUndelivered() {
        Instant pendingBefore = Instant.now().minus(pendingGrace);
        List<Long> ids = notifications.findRetryableIds(maxAttempts, NotificationStatus.FAILED,
                NotificationStatus.PENDING, pendingBefore, PageRequest.of(0, RETRY_BATCH));
        ids.forEach(this::deliver);
        return ids.size();
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(Long userId, boolean unreadOnly, Pageable pageable) {
        return PageResponse.of(notifications.findForUser(userId, unreadOnly, pageable), NotificationResponse::from);
    }

    @Transactional
    public NotificationResponse markRead(Long userId, Long notificationId) {
        Notification notification = notifications.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        notification.markRead();
        return NotificationResponse.from(notification);
    }

    private static String messageFor(ChargeProcessedEvent event) {
        String amount = NumberFormat.getCurrencyInstance(Locale.of("pt", "BR")).format(event.amount());
        String text;
        if (event.status() == TransactionStatus.APPROVED) {
            text = "Cobrança de " + amount + " em " + event.partnerName() + " debitada da sua carteira.";
        } else {
            String reason = event.rejectionReason() == null ? "" : " Motivo: " + event.rejectionReason().message();
            text = "Cobrança de " + amount + " em " + event.partnerName() + " foi recusada." + reason;
        }
        return text.length() > 255 ? text.substring(0, 255) : text;
    }
}
