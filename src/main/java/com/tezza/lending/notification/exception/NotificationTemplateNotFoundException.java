package com.tezza.lending.notification.exception;

import com.tezza.lending.common.NotificationEventType;
import com.tezza.lending.common.exception.ResourceNotFoundException;

public class NotificationTemplateNotFoundException extends ResourceNotFoundException {
    public NotificationTemplateNotFoundException(NotificationEventType eventType) {
        super("NotificationTemplate", eventType.name());
    }
}
