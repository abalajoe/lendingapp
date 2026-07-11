package com.tezza.lending.notification.service;

import com.tezza.lending.common.NotificationChannel;
import com.tezza.lending.common.NotificationEventType;
import com.tezza.lending.loan.Loan;
import com.tezza.lending.notification.NotificationEvent;
import com.tezza.lending.notification.NotificationTemplate;
import com.tezza.lending.notification.dto.NotificationDTO.*;
import com.tezza.lending.notification.exception.NotificationTemplateNotFoundException;
import com.tezza.lending.notification.repository.NotificationRepository;
import com.tezza.lending.notification.repository.NotificationTemplateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationTemplateRepository templateRepository;

    /**
     * Default channels per event type — in production this would be driven
     * by per-customer/per-product preferences (the case study's "Configurable
     * Notification Rules"). That preference model doesn't exist yet in the
     * schema, so this map is the deliberate, documented scope boundary for
     * this pass: channel routing is configurable per event type, not yet
     * per customer or per product.
     */
    private static final Map<NotificationEventType, List<NotificationChannel>> DEFAULT_CHANNELS = Map.of(
            NotificationEventType.LOAN_CREATED,       List.of(NotificationChannel.EMAIL, NotificationChannel.SMS),
            NotificationEventType.DUE_DATE_REMINDER,  List.of(NotificationChannel.SMS, NotificationChannel.PUSH),
            NotificationEventType.REPAYMENT_RECEIVED, List.of(NotificationChannel.EMAIL, NotificationChannel.SMS),
            NotificationEventType.OVERDUE_NOTICE,     List.of(NotificationChannel.EMAIL, NotificationChannel.SMS, NotificationChannel.PUSH),
            NotificationEventType.LOAN_CLOSED,        List.of(NotificationChannel.EMAIL),
            NotificationEventType.LOAN_WRITTEN_OFF,   List.of(NotificationChannel.EMAIL)
    );

    /**
     * Failures here are deliberately swallowed (logged, not rethrown): a
     * notification problem — a missing template, a bad placeholder — must
     * never roll back the loan transaction that triggered it. Disbursing a
     * loan is the thing that matters; failing to text the customer about it
     * is a support-queue issue, not a reason to undo the disbursement.
     */
    @Transactional
    public void notify(Loan loan, NotificationEventType eventType) {
        try {
            List<NotificationChannel> channels = DEFAULT_CHANNELS.getOrDefault(
                    eventType, List.of(NotificationChannel.EMAIL));
            String message = resolveTemplate(eventType, loan);

            for (NotificationChannel channel : channels) {
                dispatch(loan, eventType, channel, message);

                NotificationEvent event = NotificationEvent.builder()
                        .loan(loan)
                        .eventType(eventType)
                        .channel(channel)
                        .status("SENT")
                        .build();
                notificationRepository.save(event);
            }
        } catch (Exception ex) {
            log.warn("Failed to send {} notification for loan {}: {}", eventType, loan.getId(), ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<NotificationEventResponse> getNotificationsForLoan(UUID loanId) {
        return notificationRepository.findByLoanId(loanId).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<NotificationTemplateResponse> getAllTemplates() {
        return templateRepository.findAll().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public NotificationTemplateResponse getTemplate(NotificationEventType eventType) {
        return toResponse(findTemplateByEventType(eventType));
    }

    /**
     * Updates the message body for an event type's template. Templates are
     * seeded 1:1 with NotificationEventType (see V2 migration) rather than
     * supporting arbitrary new event types — adding a genuinely new event
     * type is a code change (new enum constant + DB CHECK constraint), not
     * a data change, so it's out of scope for this endpoint.
     */
    @Transactional
    public NotificationTemplateResponse updateTemplate(NotificationEventType eventType, String body) {
        NotificationTemplate template = findTemplateByEventType(eventType);
        template.setBody(body);
        log.info("Updated notification template for {}", eventType);
        return toResponse(templateRepository.save(template));
    }

    /**
     * Resolves template variables from the loan context.
     * Package-private (not private) so it can be unit tested directly rather
     * than only inferred from log output.
     * In production, extend this with a proper template engine and more variables.
     */
    String resolveTemplate(NotificationEventType eventType, Loan loan) {
        String body = findTemplateByEventType(eventType).getBody();
        return body
                .replace("{name}", loan.getCustomer().getFullName())
                .replace("{amount}", loan.getPrincipal().toPlainString())
                .replace("{dueDate}", loan.getDueDate().toString())
                .replace("{balance}", loan.outstandingBalance().toPlainString());
    }

    /**
     * Dispatches the message over the given channel.
     * In production each channel would have its own sender implementation
     * (e.g. SendGrid for email, Twilio for SMS, FCM for push).
     * Here we log to console to demonstrate the abstraction without external dependencies.
     */
    private void dispatch(Loan loan, NotificationEventType eventType,
                          NotificationChannel channel, String message) {
        log.info("[NOTIFICATION][{}][{}] To: {} | Message: {}",
                channel, eventType, loan.getCustomer().getEmail(), message);
    }

    private NotificationTemplate findTemplateByEventType(NotificationEventType eventType) {
        return templateRepository.findByEventType(eventType)
                .orElseThrow(() -> new NotificationTemplateNotFoundException(eventType));
    }

    private NotificationEventResponse toResponse(NotificationEvent e) {
        return new NotificationEventResponse(
                e.getId(), e.getLoan().getId(), e.getEventType(), e.getChannel(), e.getStatus(), e.getCreatedAt());
    }

    private NotificationTemplateResponse toResponse(NotificationTemplate t) {
        return new NotificationTemplateResponse(t.getId(), t.getEventType(), t.getBody(), t.getUpdatedAt());
    }
}
