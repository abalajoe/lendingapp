package com.tezza.lending.loan.service;

import com.tezza.lending.common.TenureType;
import com.tezza.lending.loan.Installment;
import com.tezza.lending.loan.Loan;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Component
public class InstallmentScheduleGenerator {

    /**
     * Generates an equal installment schedule for a loan.
     * For DAYS tenure: one installment per day (suitable for short-term products).
     * For MONTHS tenure: one installment per month over tenureValue months.
     *
     * The last installment absorbs any rounding remainder so the total always
     * sums exactly to the principal.
     */
    public List<Installment> generate(Loan loan) {
        int periods = loan.getProduct().getTenureValue();
        TenureType tenureType = loan.getProduct().getTenureType();
        BigDecimal principal = loan.getPrincipal();
        LocalDate start = loan.getOriginationDate();

        BigDecimal perInstallment = principal.divide(
                BigDecimal.valueOf(periods), 4, RoundingMode.HALF_UP);

        List<Installment> schedule = new ArrayList<>();
        BigDecimal runningTotal = BigDecimal.ZERO;

        for (int i = 1; i <= periods; i++) {
            LocalDate dueDate = tenureType == TenureType.MONTHS
                    ? start.plusMonths(i)
                    : start.plusDays(i);

            BigDecimal amount;
            if (i == periods) {
                // Last installment absorbs rounding difference
                amount = principal.subtract(runningTotal);
            } else {
                amount = perInstallment;
                runningTotal = runningTotal.add(amount);
            }

            schedule.add(Installment.builder()
                    .loan(loan)
                    .sequence(i)
                    .amountDue(amount)
                    .dueDate(dueDate)
                    .paid(false)
                    .build());
        }

        return schedule;
    }
}