package com.autopass.modules.notification.dto;

import com.autopass.modules.notification.entity.Notification;
import com.autopass.modules.notification.enums.NotificationStatus;
import com.autopass.modules.notification.enums.NotificationType;

import java.time.Instant;

public record NotificationResponse(Long id, NotificationType type, String title, String message,
                                   NotificationStatus status, Long transactionId, Instant createdAt,
                                   Instant readAt) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.getStatus(),
                n.getTransactionId(), n.getCreatedAt(), n.getReadAt());
    }
}
