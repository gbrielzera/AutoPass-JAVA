package com.autopass.modules.notification.listener;

import com.autopass.config.AsyncConfig;
import com.autopass.modules.notification.service.NotificationService;
import com.autopass.modules.transaction.event.ChargeProcessedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Reacts to a charge only after its database transaction has committed (so a rolled-back charge
 * never notifies anyone) and off the request thread (so the partner's response never waits for
 * notification work).
 */
@Component
public class ChargeNotificationListener {

    private static final Logger log = LoggerFactory.getLogger(ChargeNotificationListener.class);

    private final NotificationService service;

    public ChargeNotificationListener(NotificationService service) {
        this.service = service;
    }

    @Async(AsyncConfig.NOTIFICATION_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onChargeProcessed(ChargeProcessedEvent event) {
        Long notificationId;
        try {
            notificationId = service.create(event);
        } catch (DataIntegrityViolationException duplicate) {
            log.debug("Notification for transaction {} already exists", event.transactionId());
            return;
        }
        service.deliver(notificationId);
    }
}
