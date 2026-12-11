package com.autopass.modules.notification.service;

import com.autopass.modules.notification.entity.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Simulated channel: this project has no real push/email provider, so "sending" is a log line.
 * It deliberately logs ids only, never the message text.
 */
@Component
public class LoggingNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingNotificationSender.class);

    @Override
    public void send(Notification notification) {
        log.info("Simulated delivery of {} notification {} to user {}", notification.getType(),
                notification.getId(), notification.getUserId());
    }
}
