package com.tezza.lending.loan.dto;

import com.tezza.lending.common.BillingCycleType;
import com.tezza.lending.common.FeeType;
import com.tezza.lending.common.LoanState;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public class LoanDTO {

    public record DisburseLoanRequest(
            @NotNull UUID customerId,
            @NotNull UUID productId,
            @NotNull @Positive BigDecimal principal,
            BillingCycleType billingCycleType
    ) {}

    public record RepayLoanRequest(
            @NotNull @Positive BigDecimal amount
    ) {}

    public record LoanResponse(
            UUID id,
            UUID customerId,
            UUID productId,
            BigDecimal principal,
            BigDecimal outstandingBalance,
            LoanState state,
            LocalDate originationDate,
            LocalDate dueDate,
            List<InstallmentResponse> installments,
            List<RepaymentResponse> repayments,
            List<AppliedFeeResponse> appliedFees,
            Instant createdAt
    ) {}

    public record InstallmentResponse(
            UUID id,
            Integer sequence,
            BigDecimal amountDue,
            LocalDate dueDate,
            boolean paid
    ) {}

    public record RepaymentResponse(
            UUID id,
            BigDecimal amount,
            LocalDate paidDate
    ) {}

    public record AppliedFeeResponse(
            UUID id,
            FeeType feeType,
            BigDecimal amount,
            LocalDate appliedDate
    ) {}

    public record LoanSummaryResponse(
            UUID id,
            LoanState state,
            BigDecimal principal,
            BigDecimal outstandingBalance,
            LocalDate dueDate
    ) {}
}