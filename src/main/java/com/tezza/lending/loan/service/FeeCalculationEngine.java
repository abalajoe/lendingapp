package com.tezza.lending.loan.service;

import com.tezza.lending.common.FeeCalculationMethod;
import com.tezza.lending.common.FeeType;
import com.tezza.lending.loan.AppliedFee;
import com.tezza.lending.loan.AppliedFeeRepository;
import com.tezza.lending.loan.Loan;
import com.tezza.lending.product.FeeConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class FeeCalculationEngine {

    private final AppliedFeeRepository appliedFeeRepository;

    /**
     * Computes and persists the service fee for a newly disbursed loan.
     * Service fee is applied once at origination.
     */
    public void applyServiceFee(Loan loan) {
        List<FeeConfig> serviceConfigs = loan.getProduct().getFeeConfigs().stream()
                .filter(f -> f.getFeeType() == FeeType.SERVICE)
                .toList();

        for (FeeConfig config : serviceConfigs) {
            BigDecimal feeAmount = calculateAmount(config, loan.getPrincipal());
            AppliedFee fee = AppliedFee.builder()
                    .loan(loan)
                    .feeType(FeeType.SERVICE)
                    .amount(feeAmount)
                    .appliedDate(loan.getOriginationDate())
                    .build();
            loan.addAppliedFee(fee);
            log.info("Applied SERVICE fee of {} to loan {}", feeAmount, loan.getId());
        }
    }

    /**
     * Accrues a daily fee on the loan for the given date.
     * Idempotent — will not apply the same fee twice for the same date.
     */
    public void applyDailyFee(Loan loan, LocalDate date) {
        List<FeeConfig> dailyConfigs = loan.getProduct().getFeeConfigs().stream()
                .filter(f -> f.getFeeType() == FeeType.DAILY)
                .toList();

        for (FeeConfig config : dailyConfigs) {
            boolean alreadyApplied = appliedFeeRepository
                    .existsByLoanIdAndFeeTypeAndAppliedDate(loan.getId(), FeeType.DAILY, date);

            if (alreadyApplied) {
                log.debug("Daily fee already applied for loan {} on {}", loan.getId(), date);
                continue;
            }

            BigDecimal feeAmount = calculateAmount(config, loan.getPrincipal());
            AppliedFee fee = AppliedFee.builder()
                    .loan(loan)
                    .feeType(FeeType.DAILY)
                    .amount(feeAmount)
                    .appliedDate(date)
                    .build();
            loan.addAppliedFee(fee);
            log.info("Applied DAILY fee of {} to loan {} on {}", feeAmount, loan.getId(), date);
        }
    }

    /**
     * Evaluates late fee configs for the loan.
     * A late fee triggers when the number of days past due matches or exceeds daysAfterDue.
     */
    public void applyLateFees(Loan loan, LocalDate today) {
        // NOTE: Period.getDays() (from LocalDate#until) only returns the
        // day-of-month component after normalizing into years/months/days —
        // e.g. a loan 40 days overdue would normalize to "1 month, 9 days"
        // and getDays() would return 9, silently under-counting. ChronoUnit
        // gives the true elapsed day count regardless of how overdue it is.
        long daysOverdue = ChronoUnit.DAYS.between(loan.getDueDate(), today);
        if (daysOverdue <= 0) return;

        List<FeeConfig> lateConfigs = loan.getProduct().getFeeConfigs().stream()
                .filter(f -> f.getFeeType() == FeeType.LATE)
                .filter(f -> f.getDaysAfterDue() != null && daysOverdue >= f.getDaysAfterDue())
                .toList();

        for (FeeConfig config : lateConfigs) {
            // Only apply the late fee once per daysAfterDue threshold
            LocalDate triggerDate = loan.getDueDate().plusDays(config.getDaysAfterDue());
            boolean alreadyApplied = appliedFeeRepository
                    .existsByLoanIdAndFeeTypeAndAppliedDate(loan.getId(), FeeType.LATE, triggerDate);

            if (alreadyApplied) {
                log.debug("Late fee already applied for loan {} at trigger date {}", loan.getId(), triggerDate);
                continue;
            }

            BigDecimal feeAmount = calculateAmount(config, loan.getPrincipal());
            AppliedFee fee = AppliedFee.builder()
                    .loan(loan)
                    .feeType(FeeType.LATE)
                    .amount(feeAmount)
                    .appliedDate(triggerDate)
                    .build();
            loan.addAppliedFee(fee);
            log.info("Applied LATE fee of {} to loan {} (triggered at {} days overdue)",
                    feeAmount, loan.getId(), config.getDaysAfterDue());
        }
    }

    /**
     * Core calculation: apply fixed amount or percentage of principal.
     */
    private BigDecimal calculateAmount(FeeConfig config, BigDecimal principal) {
        if (config.getCalcMethod() == FeeCalculationMethod.FIXED) {
            return config.getValue().setScale(4, RoundingMode.HALF_UP);
        }
        // PERCENTAGE: value is e.g. 2.5 meaning 2.5%
        return principal
                .multiply(config.getValue())
                .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
    }
}