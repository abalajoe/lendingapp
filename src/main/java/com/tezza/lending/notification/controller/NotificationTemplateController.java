package com.tezza.lending.notification.controller;

import com.tezza.lending.common.NotificationEventType;
import com.tezza.lending.notification.dto.NotificationDTO.*;
import com.tezza.lending.notification.service.NotificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/notification-templates")
@RequiredArgsConstructor
public class NotificationTemplateController {

    private final NotificationService notificationService;

    @GetMapping
    public ResponseEntity<List<NotificationTemplateResponse>> getAllTemplates() {
        return ResponseEntity.ok(notificationService.getAllTemplates());
    }

    @GetMapping("/{eventType}")
    public ResponseEntity<NotificationTemplateResponse> getTemplate(@PathVariable NotificationEventType eventType) {
        return ResponseEntity.ok(notificationService.getTemplate(eventType));
    }

    @PutMapping("/{eventType}")
    public ResponseEntity<NotificationTemplateResponse> updateTemplate(
            @PathVariable NotificationEventType eventType,
            @Valid @RequestBody UpdateTemplateRequest request) {
        return ResponseEntity.ok(notificationService.updateTemplate(eventType, request.body()));
    }
}
