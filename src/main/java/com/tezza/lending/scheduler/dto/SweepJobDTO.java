package com.tezza.lending.scheduler.dto;

import java.time.LocalDate;

public class SweepJobDTO {

    public record SweepSummary(
            LocalDate ranFor,
            int activeLoansProcessed,
            int loansTransitionedToOverdue,
            int dueDateRemindersSent
    ) {}
}
