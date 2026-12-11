package com.autopass.modules.notification.service;

import com.autopass.modules.notification.entity.Notification;

/**
 * Delivery channel (push, email, SMS...). Throws when the message could not be delivered.
 */
public interface NotificationSender {

    void send(Notification notification);
}
