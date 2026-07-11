package com.tezza.lending.scheduler.service;

import com.tezza.lending.common.LoanState;
import com.tezza.lending.common.NotificationEventType;
import com.tezza.lending.loan.Loan;
import com.tezza.lending.loan.LoanRepository;
import com.tezza.lending.loan.service.FeeCalculationEngine;
import com.tezza.lending.loan.service.LoanStateManager;
import com.tezza.lending.notification.service.NotificationService;
import com.tezza.lending.scheduler.dto.SweepJobDTO.SweepSummary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * The sweep job that keeps loan state honest day-to-day: flags loans that
 * have gone past due, accrues daily/late fees, and fires due-date reminders.
 * <p>
 * Deliberately split from {@link com.tezza.lending.scheduler.SweepJobScheduler}
 * (the {@code @Scheduled} entry point) so this logic can be unit tested and
 * manually triggered (see {@code SweepJobController}) without waiting on a cron.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SweepJobService {

    /** How many days out to start reminding a customer their loan is due. */
    private static final int DUE_DATE_REMINDER_WINDOW_DAYS = 3;

    private final LoanRepository loanRepository;
    private final LoanStateManager loanStateManager;
    private final FeeCalculationEngine feeCalculationEngine;
    private final NotificationService notificationService;

    @Transactional
    public SweepSummary runDailySweep() {
        LocalDate today = LocalDate.now();

        List<Loan> activeLoans = loanRepository.findByStateIn(List.of(LoanState.OPEN, LoanState.OVERDUE));
        int transitionedToOverdue = 0;
        for (Loan loan : activeLoans) {
            if (processLoan(loan, today)) {
                transitionedToOverdue++;
            }
        }

        int remindersSent = sendDueDateReminders(today);

        SweepSummary summary = new SweepSummary(today, activeLoans.size(), transitionedToOverdue, remindersSent);
        log.info("Sweep job for {} complete: {} active loan(s) processed, {} transitioned to OVERDUE, {} due-date reminder(s) sent",
                summary.ranFor(), summary.activeLoansProcessed(), summary.loansTransitionedToOverdue(), summary.dueDateRemindersSent());
        return summary;
    }

    /**
     * Processes a single loan: overdue transition (if applicable), then fee
     * accrual. Order matters — a loan that goes OPEN → OVERDUE today should
     * have late fees evaluated against it in the same pass, not wait until
     * tomorrow's run.
     *
     * @return true if this loan was transitioned to OVERDUE during this call
     */
    private boolean processLoan(Loan loan, LocalDate today) {
        boolean justWentOverdue = false;

        if (loan.getState() == LoanState.OPEN && loan.getDueDate().isBefore(today)) {
            loanStateManager.transition(loan, LoanState.OVERDUE);
            justWentOverdue = true;
        }

        // Idempotent per (loan, feeType, date) — see FeeCalculationEngine — so
        // re-running the sweep for the same day never double-charges.
        feeCalculationEngine.applyDailyFee(loan, today);
        if (loan.getState() == LoanState.OVERDUE) {
            feeCalculationEngine.applyLateFees(loan, today);
        }

        loanRepository.save(loan);

        if (justWentOverdue) {
            notificationService.notify(loan, NotificationEventType.OVERDUE_NOTICE);
        }
        return justWentOverdue;
    }

    private int sendDueDateReminders(LocalDate today) {
        LocalDate windowEnd = today.plusDays(DUE_DATE_REMINDER_WINDOW_DAYS);
        List<Loan> loansDueSoon = loanRepository.findLoansDueBetween(today, windowEnd);
        loansDueSoon.forEach(loan -> notificationService.notify(loan, NotificationEventType.DUE_DATE_REMINDER));
        return loansDueSoon.size();
    }
}
