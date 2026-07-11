package com.tezza.lending.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class CustomerDTO {

    public record CreateCustomerRequest(
            @NotBlank String fullName,
            @NotBlank @Email String email,
            @Pattern(regexp = "^\\+?[0-9 ()-]{7,20}$", message = "phone must be a valid number") String phone,
            @NotNull @Positive BigDecimal initialLoanLimit
    ) {}

    public record CustomerResponse(
            UUID id,
            String fullName,
            String email,
            String phone,
            Instant createdAt
    ) {}

    public record LoanLimitResponse(
            UUID id,
            UUID customerId,
            BigDecimal maxAmount,
            BigDecimal availableAmount
    ) {}

    public record UpdateLoanLimitRequest(
            @NotNull @Positive BigDecimal newMaxAmount
    ) {}
}