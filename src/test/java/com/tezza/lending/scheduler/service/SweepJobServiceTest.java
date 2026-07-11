package com.tezza.lending.scheduler.service;

import com.tezza.lending.common.FeeCalculationMethod;
import com.tezza.lending.common.FeeType;
import com.tezza.lending.common.LoanState;
import com.tezza.lending.common.NotificationEventType;
import com.tezza.lending.common.TenureType;
import com.tezza.lending.customer.Customer;
import com.tezza.lending.loan.AppliedFeeRepository;
import com.tezza.lending.loan.Loan;
import com.tezza.lending.loan.LoanRepository;
import com.tezza.lending.loan.service.FeeCalculationEngine;
import com.tezza.lending.loan.service.LoanStateManager;
import com.tezza.lending.notification.service.NotificationService;
import com.tezza.lending.product.FeeConfig;
import com.tezza.lending.product.Product;
import com.tezza.lending.scheduler.dto.SweepJobDTO.SweepSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SweepJobServiceTest {

    @Mock
    private LoanRepository loanRepository;

    @Mock
    private AppliedFeeRepository appliedFeeRepository;

    @Mock
    private NotificationService notificationService;

    private SweepJobService sweepJobService;

    private Customer customer;
    private Product dailyAndLateFeeProduct;

    @BeforeEach
    void setUp() {
        sweepJobService = new SweepJobService(
                loanRepository,
                new LoanStateManager(),
                new FeeCalculationEngine(appliedFeeRepository),
                notificationService);

        customer = Customer.builder().id(UUID.randomUUID()).fullName("Jane").email("jane@x.com")
                .createdAt(Instant.now()).build();

        dailyAndLateFeeProduct = Product.builder()
                .id(UUID.randomUUID()).name("Daily+Late Fee Product")
                .tenureType(TenureType.DAYS).tenureValue(30).installment(false)
                .createdAt(Instant.now()).build();
        dailyAndLateFeeProduct.addFeeConfig(FeeConfig.builder().id(UUID.randomUUID())
                .feeType(FeeType.DAILY).calcMethod(FeeCalculationMethod.FIXED)
                .value(new BigDecimal("5.00")).build());
        dailyAndLateFeeProduct.addFeeConfig(FeeConfig.builder().id(UUID.randomUUID())
                .feeType(FeeType.LATE).calcMethod(FeeCalculationMethod.FIXED)
                .value(new BigDecimal("200.00")).daysAfterDue(5).build());

        when(loanRepository.save(any(Loan.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void runDailySweep_transitionsPastDueOpenLoanToOverdueAndNotifies() {
        Loan loan = loan(LoanState.OPEN, LocalDate.now().minusDays(1));
        when(loanRepository.findByStateIn(List.of(LoanState.OPEN, LoanState.OVERDUE)))
                .thenReturn(List.of(loan));
        when(loanRepository.findLoansDueBetween(any(), any())).thenReturn(List.of());

        SweepSummary summary = sweepJobService.runDailySweep();

        assertThat(loan.getState()).isEqualTo(LoanState.OVERDUE);
        assertThat(summary.loansTransitionedToOverdue()).isEqualTo(1);
        verify(notificationService).notify(loan, NotificationEventType.OVERDUE_NOTICE);
    }

    @Test
    void runDailySweep_doesNotTransitionLoanNotYetPastDue() {
        Loan loan = loan(LoanState.OPEN, LocalDate.now().plusDays(10));
        when(loanRepository.findByStateIn(List.of(LoanState.OPEN, LoanState.OVERDUE)))
                .thenReturn(List.of(loan));
        when(loanRepository.findLoansDueBetween(any(), any())).thenReturn(List.of());

        SweepSummary summary = sweepJobService.runDailySweep();

        assertThat(loan.getState()).isEqualTo(LoanState.OPEN);
        assertThat(summary.loansTransitionedToOverdue()).isZero();
        verify(notificationService, never()).notify(any(), eq(NotificationEventType.OVERDUE_NOTICE));
    }

    @Test
    void runDailySweep_appliesDailyFeeToBothOpenAndOverdueLoans() {
        Loan openLoan = loan(LoanState.OPEN, LocalDate.now().plusDays(10));
        Loan overdueLoan = loan(LoanState.OVERDUE, LocalDate.now().minusDays(10));
        when(loanRepository.findByStateIn(List.of(LoanState.OPEN, LoanState.OVERDUE)))
                .thenReturn(List.of(openLoan, overdueLoan));
        when(loanRepository.findLoansDueBetween(any(), any())).thenReturn(List.of());

        sweepJobService.runDailySweep();

        assertThat(openLoan.getAppliedFees()).anyMatch(f -> f.getFeeType() == FeeType.DAILY);
        assertThat(overdueLoan.getAppliedFees()).anyMatch(f -> f.getFeeType() == FeeType.DAILY);
    }

    @Test
    void runDailySweep_appliesLateFeeOnlyOnceThresholdReachedOnOverdueLoan() {
        // 10 days overdue, threshold is 5 days -> late fee should apply
        Loan overdueLoan = loan(LoanState.OVERDUE, LocalDate.now().minusDays(10));
        when(loanRepository.findByStateIn(List.of(LoanState.OPEN, LoanState.OVERDUE)))
                .thenReturn(List.of(overdueLoan));
        when(loanRepository.findLoansDueBetween(any(), any())).thenReturn(List.of());

        sweepJobService.runDailySweep();

        assertThat(overdueLoan.getAppliedFees()).anyMatch(f -> f.getFeeType() == FeeType.LATE);
    }

    @Test
    void runDailySweep_doesNotApplyLateFeeToAnOpenLoanThatIsNotYetOverdue() {
        Loan openLoan = loan(LoanState.OPEN, LocalDate.now().plusDays(10));
        when(loanRepository.findByStateIn(List.of(LoanState.OPEN, LoanState.OVERDUE)))
                .thenReturn(List.of(openLoan));
        when(loanRepository.findLoansDueBetween(any(), any())).thenReturn(List.of());

        sweepJobService.runDailySweep();

        assertThat(openLoan.getAppliedFees()).noneMatch(f -> f.getFeeType() == FeeType.LATE);
    }

    @Test
    void runDailySweep_evaluatesLateFeesForLoansThatJustWentOverdueInThisSameRun() {
        // due 6 days ago, threshold is 5 days -> should transition to OVERDUE
        // AND have the late fee applied in the same sweep pass, not next run.
        Loan loan = loan(LoanState.OPEN, LocalDate.now().minusDays(6));
        when(loanRepository.findByStateIn(List.of(LoanState.OPEN, LoanState.OVERDUE)))
                .thenReturn(List.of(loan));
        when(loanRepository.findLoansDueBetween(any(), any())).thenReturn(List.of());

        sweepJobService.runDailySweep();

        assertThat(loan.getState()).isEqualTo(LoanState.OVERDUE);
        assertThat(loan.getAppliedFees()).anyMatch(f -> f.getFeeType() == FeeType.LATE);
    }

    @Test
    void runDailySweep_sendsDueDateRemindersForLoansInTheReminderWindow() {
        Loan dueSoonLoan = loan(LoanState.OPEN, LocalDate.now().plusDays(2));
        when(loanRepository.findByStateIn(List.of(LoanState.OPEN, LoanState.OVERDUE)))
                .thenReturn(List.of(dueSoonLoan));
        when(loanRepository.findLoansDueBetween(eq(LocalDate.now()), eq(LocalDate.now().plusDays(3))))
                .thenReturn(List.of(dueSoonLoan));

        SweepSummary summary = sweepJobService.runDailySweep();

        assertThat(summary.dueDateRemindersSent()).isEqualTo(1);
        verify(notificationService).notify(dueSoonLoan, NotificationEventType.DUE_DATE_REMINDER);
    }

    @Test
    void runDailySweep_summaryCountsReflectActualWork() {
        Loan pastDue = loan(LoanState.OPEN, LocalDate.now().minusDays(1));
        Loan stillOpen = loan(LoanState.OPEN, LocalDate.now().plusDays(20));
        when(loanRepository.findByStateIn(List.of(LoanState.OPEN, LoanState.OVERDUE)))
                .thenReturn(List.of(pastDue, stillOpen));
        when(loanRepository.findLoansDueBetween(any(), any())).thenReturn(List.of());

        SweepSummary summary = sweepJobService.runDailySweep();

        assertThat(summary.activeLoansProcessed()).isEqualTo(2);
        assertThat(summary.loansTransitionedToOverdue()).isEqualTo(1);
        assertThat(summary.dueDateRemindersSent()).isZero();
        assertThat(summary.ranFor()).isEqualTo(LocalDate.now());
    }

    private Loan loan(LoanState state, LocalDate dueDate) {
        return Loan.builder()
                .id(UUID.randomUUID()).customer(customer).product(dailyAndLateFeeProduct)
                .principal(new BigDecimal("1000.00")).state(state)
                .originationDate(LocalDate.now().minusDays(30)).dueDate(dueDate)
                .createdAt(Instant.now()).build();
    }
}
