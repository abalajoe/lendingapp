package com.tezza.lending.notification.dto;

import com.tezza.lending.common.NotificationChannel;
import com.tezza.lending.common.NotificationEventType;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.UUID;

public class NotificationDTO {

    public record NotificationEventResponse(
            UUID id,
            UUID loanId,
            NotificationEventType eventType,
            NotificationChannel channel,
            String status,
            Instant createdAt
    ) {}

    public record NotificationTemplateResponse(
            UUID id,
            NotificationEventType eventType,
            String body,
            Instant updatedAt
    ) {}

    public record UpdateTemplateRequest(
            @NotBlank String body
    ) {}
}
