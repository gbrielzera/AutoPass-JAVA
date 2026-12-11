package com.autopass.modules.notification.listener;

import com.autopass.modules.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically re-attempts notifications whose delivery failed. Note: with several application
 * instances every instance runs this job; a real deployment would add a distributed lock.
 */
@Component
public class NotificationRetryJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationRetryJob.class);

    private final NotificationService service;

    public NotificationRetryJob(NotificationService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${autopass.notifications.retry-delay:PT1M}",
            initialDelayString = "${autopass.notifications.retry-delay:PT1M}")
    public void retry() {
        int attempted = service.retryUndelivered();
        if (attempted > 0) {
            log.info("Retried {} undelivered notification(s)", attempted);
        }
    }
}
