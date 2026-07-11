package com.tezza.lending.notification.service;

import com.tezza.lending.common.NotificationEventType;
import com.tezza.lending.customer.Customer;
import com.tezza.lending.loan.Loan;
import com.tezza.lending.notification.NotificationTemplate;
import com.tezza.lending.notification.dto.NotificationDTO.*;
import com.tezza.lending.notification.exception.NotificationTemplateNotFoundException;
import com.tezza.lending.notification.repository.NotificationRepository;
import com.tezza.lending.notification.repository.NotificationTemplateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private NotificationTemplateRepository templateRepository;

    private NotificationService notificationService;

    private Loan loan;

    @BeforeEach
    void setUp() {
        notificationService = new NotificationService(notificationRepository, templateRepository);

        Customer customer = Customer.builder().id(UUID.randomUUID())
                .fullName("Jane Doe").email("jane@example.com").createdAt(Instant.now()).build();

        loan = Loan.builder()
                .id(UUID.randomUUID()).customer(customer)
                .principal(new BigDecimal("1000.00"))
                .dueDate(LocalDate.of(2026, 8, 1))
                .createdAt(Instant.now())
                .build();
    }

    @Test
    void resolveTemplate_substitutesAllPlaceholdersFromLoanContext() {
        NotificationTemplate template = NotificationTemplate.builder()
                .eventType(NotificationEventType.LOAN_CREATED)
                .body("Dear {name}, your loan of {amount} is due {dueDate}, balance {balance}.")
                .updatedAt(Instant.now()).build();
        when(templateRepository.findByEventType(NotificationEventType.LOAN_CREATED))
                .thenReturn(Optional.of(template));

        String resolved = notificationService.resolveTemplate(NotificationEventType.LOAN_CREATED, loan);

        assertThat(resolved).isEqualTo("Dear Jane Doe, your loan of 1000.00 is due 2026-08-01, balance 1000.00.");
    }

    @Test
    void notify_dispatchesToEveryConfiguredChannelForTheEventType() {
        NotificationTemplate template = NotificationTemplate.builder()
                .eventType(NotificationEventType.LOAN_CREATED)
                .body("Dear {name}, loan created.")
                .updatedAt(Instant.now()).build();
        when(templateRepository.findByEventType(NotificationEventType.LOAN_CREATED))
                .thenReturn(Optional.of(template));

        notificationService.notify(loan, NotificationEventType.LOAN_CREATED);

        // LOAN_CREATED is configured for EMAIL + SMS
        verify(notificationRepository, times(2)).save(any());
    }

    @Test
    void notify_swallowsFailuresRatherThanPropagatingThem() {
        when(templateRepository.findByEventType(NotificationEventType.LOAN_CREATED))
                .thenReturn(Optional.empty());

        assertThatCode(() -> notificationService.notify(loan, NotificationEventType.LOAN_CREATED))
                .doesNotThrowAnyException();

        verify(notificationRepository, never()).save(any());
    }

    @Test
    void getTemplate_stillThrowsForTheManagementApi_evenThoughNotifyDoesNot() {
        when(templateRepository.findByEventType(NotificationEventType.OVERDUE_NOTICE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.getTemplate(NotificationEventType.OVERDUE_NOTICE))
                .isInstanceOf(NotificationTemplateNotFoundException.class);
    }

    @Test
    void updateTemplate_persistsNewBody() {
        NotificationTemplate template = NotificationTemplate.builder()
                .id(UUID.randomUUID()).eventType(NotificationEventType.LOAN_CLOSED)
                .body("old body").updatedAt(Instant.now()).build();
        when(templateRepository.findByEventType(NotificationEventType.LOAN_CLOSED))
                .thenReturn(Optional.of(template));
        when(templateRepository.save(any(NotificationTemplate.class))).thenAnswer(inv -> inv.getArgument(0));

        NotificationTemplateResponse response = notificationService.updateTemplate(
                NotificationEventType.LOAN_CLOSED, "new body {name}");

        assertThat(response.body()).isEqualTo("new body {name}");
        verify(templateRepository).save(template);
    }

    @Test
    void getAllTemplates_mapsEntitiesToResponses() {
        NotificationTemplate t1 = NotificationTemplate.builder().id(UUID.randomUUID())
                .eventType(NotificationEventType.LOAN_CREATED).body("a").updatedAt(Instant.now()).build();
        NotificationTemplate t2 = NotificationTemplate.builder().id(UUID.randomUUID())
                .eventType(NotificationEventType.LOAN_CLOSED).body("b").updatedAt(Instant.now()).build();
        when(templateRepository.findAll()).thenReturn(List.of(t1, t2));

        List<NotificationTemplateResponse> responses = notificationService.getAllTemplates();

        assertThat(responses).hasSize(2)
                .extracting(NotificationTemplateResponse::eventType)
                .containsExactlyInAnyOrder(NotificationEventType.LOAN_CREATED, NotificationEventType.LOAN_CLOSED);
    }

    @Test
    void getNotificationsForLoan_returnsEmptyListWhenNoneSent() {
        when(notificationRepository.findByLoanId(loan.getId())).thenReturn(List.of());

        List<NotificationEventResponse> responses = notificationService.getNotificationsForLoan(loan.getId());

        assertThat(responses).isEmpty();
    }
}
