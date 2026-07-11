package com.tezza.lending.loan.service;

import com.tezza.lending.common.FeeCalculationMethod;
import com.tezza.lending.common.FeeType;
import com.tezza.lending.common.TenureType;
import com.tezza.lending.customer.Customer;
import com.tezza.lending.loan.AppliedFeeRepository;
import com.tezza.lending.loan.Loan;
import com.tezza.lending.product.FeeConfig;
import com.tezza.lending.product.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FeeCalculationEngineTest {

    @Mock
    private AppliedFeeRepository appliedFeeRepository;

    private FeeCalculationEngine engine;

    @BeforeEach
    void setUp() {
        engine = new FeeCalculationEngine(appliedFeeRepository);
    }

    @Test
    void applyLateFees_triggersOnThresholdWhenOverdueByMoreThanAMonth() {
        // Regression test: LocalDate#until(...).getDays() normalizes into
        // years/months/days, so 40 days overdue would report as "1 month, 9
        // days" -> getDays() == 9, which would wrongly miss a 35-day threshold.
        // ChronoUnit.DAYS.between must be used instead.
        Product product = productWithLateFee(35);
        Loan loan = loanDueOn(product, LocalDate.of(2026, 1, 1));
        LocalDate today = LocalDate.of(2026, 1, 1).plusDays(40); // 40 days overdue

        when(appliedFeeRepository.existsByLoanIdAndFeeTypeAndAppliedDate(any(), any(), any()))
                .thenReturn(false);

        engine.applyLateFees(loan, today);

        assertThat(loan.getAppliedFees()).hasSize(1);
        assertThat(loan.getAppliedFees().get(0).getFeeType()).isEqualTo(FeeType.LATE);
    }

    @Test
    void applyLateFees_doesNotTriggerBeforeThreshold() {
        Product product = productWithLateFee(35);
        Loan loan = loanDueOn(product, LocalDate.of(2026, 1, 1));
        LocalDate today = LocalDate.of(2026, 1, 1).plusDays(10); // only 10 days overdue

        engine.applyLateFees(loan, today);

        assertThat(loan.getAppliedFees()).isEmpty();
    }

    @Test
    void applyLateFees_isIdempotentForTheSameTriggerDate() {
        Product product = productWithLateFee(5);
        Loan loan = loanDueOn(product, LocalDate.of(2026, 1, 1));
        LocalDate today = LocalDate.of(2026, 1, 1).plusDays(10);

        when(appliedFeeRepository.existsByLoanIdAndFeeTypeAndAppliedDate(any(), any(), any()))
                .thenReturn(true); // already applied for this trigger date

        engine.applyLateFees(loan, today);

        assertThat(loan.getAppliedFees()).isEmpty();
    }

    @Test
    void applyDailyFee_isIdempotentForTheSameDate() {
        Product product = Product.builder().id(UUID.randomUUID()).name("Daily Fee Product")
                .tenureType(TenureType.DAYS).tenureValue(30).installment(false)
                .createdAt(Instant.now()).build();
        product.addFeeConfig(FeeConfig.builder().id(UUID.randomUUID())
                .feeType(FeeType.DAILY).calcMethod(FeeCalculationMethod.FIXED)
                .value(new BigDecimal("5.00")).build());
        Loan loan = loanDueOn(product, LocalDate.now().plusDays(20));

        when(appliedFeeRepository.existsByLoanIdAndFeeTypeAndAppliedDate(loan.getId(), FeeType.DAILY, LocalDate.now()))
                .thenReturn(true);

        engine.applyDailyFee(loan, LocalDate.now());

        assertThat(loan.getAppliedFees()).isEmpty();
    }

    private Product productWithLateFee(int daysAfterDue) {
        Product product = Product.builder().id(UUID.randomUUID()).name("Late Fee Product")
                .tenureType(TenureType.DAYS).tenureValue(30).installment(false)
                .createdAt(Instant.now()).build();
        product.addFeeConfig(FeeConfig.builder().id(UUID.randomUUID())
                .feeType(FeeType.LATE).calcMethod(FeeCalculationMethod.FIXED)
                .value(new BigDecimal("200.00")).daysAfterDue(daysAfterDue).build());
        return product;
    }

    private Loan loanDueOn(Product product, LocalDate dueDate) {
        Customer customer = Customer.builder().id(UUID.randomUUID()).fullName("Jane").email("jane@x.com")
                .createdAt(Instant.now()).build();
        return Loan.builder()
                .id(UUID.randomUUID()).customer(customer).product(product)
                .principal(new BigDecimal("1000.00"))
                .originationDate(dueDate.minusDays(30)).dueDate(dueDate)
                .createdAt(Instant.now()).build();
    }
}
