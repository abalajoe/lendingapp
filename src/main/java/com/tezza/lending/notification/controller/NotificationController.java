package com.tezza.lending.notification.controller;

import com.tezza.lending.notification.dto.NotificationDTO.*;
import com.tezza.lending.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    /** Notification audit trail for a loan, e.g. GET /api/v1/notifications?loanId=... */
    @GetMapping
    public ResponseEntity<List<NotificationEventResponse>> getNotificationsForLoan(@RequestParam UUID loanId) {
        return ResponseEntity.ok(notificationService.getNotificationsForLoan(loanId));
    }
}
