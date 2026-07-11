package com.tezza.lending.product.dto;

import com.tezza.lending.common.FeeCalculationMethod;
import com.tezza.lending.common.FeeType;
import com.tezza.lending.common.TenureType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class ProductDTO {

    public record CreateProductRequest(
            @NotBlank String name,
            @NotNull TenureType tenureType,
            @NotNull @Positive Integer tenureValue,
            @NotNull Boolean installment,
            @Valid List<FeeConfigRequest> feeConfigs
    ) {}

    public record FeeConfigRequest(
            @NotNull FeeType feeType,
            @NotNull FeeCalculationMethod calcMethod,
            @NotNull @Positive BigDecimal value,
            Integer daysAfterDue
    ) {}

    public record ProductResponse(
            UUID id,
            String name,
            TenureType tenureType,
            Integer tenureValue,
            boolean installment,
            List<FeeConfigResponse> feeConfigs,
            Instant createdAt
    ) {}

    public record FeeConfigResponse(
            UUID id,
            FeeType feeType,
            FeeCalculationMethod calcMethod,
            BigDecimal value,
            Integer daysAfterDue
    ) {}
}