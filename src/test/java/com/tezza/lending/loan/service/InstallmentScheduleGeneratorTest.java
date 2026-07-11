package com.tezza.lending.loan.service;

import com.tezza.lending.common.TenureType;
import com.tezza.lending.customer.Customer;
import com.tezza.lending.loan.Installment;
import com.tezza.lending.loan.Loan;
import com.tezza.lending.product.Product;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InstallmentScheduleGeneratorTest {

    private final InstallmentScheduleGenerator generator = new InstallmentScheduleGenerator();

    @Test
    void generate_monthsTenure_splitsEquallyWithOneInstallmentPerMonth() {
        LocalDate start = LocalDate.of(2026, 1, 15);
        Loan loan = loan(TenureType.MONTHS, 3, new BigDecimal("9000.00"), start);

        List<Installment> schedule = generator.generate(loan);

        assertThat(schedule).hasSize(3);
        assertThat(schedule).extracting(Installment::getSequence).containsExactly(1, 2, 3);
        assertThat(schedule).extracting(Installment::getDueDate)
                .containsExactly(
                        LocalDate.of(2026, 2, 15),
                        LocalDate.of(2026, 3, 15),
                        LocalDate.of(2026, 4, 15));
        assertThat(schedule).allSatisfy(i -> assertThat(i.getAmountDue()).isEqualByComparingTo("3000.00"));
    }

    @Test
    void generate_daysTenure_oneInstallmentPerDay() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        Loan loan = loan(TenureType.DAYS, 5, new BigDecimal("500.00"), start);

        List<Installment> schedule = generator.generate(loan);

        assertThat(schedule).hasSize(5);
        assertThat(schedule).extracting(Installment::getDueDate)
                .containsExactly(
                        LocalDate.of(2026, 1, 2),
                        LocalDate.of(2026, 1, 3),
                        LocalDate.of(2026, 1, 4),
                        LocalDate.of(2026, 1, 5),
                        LocalDate.of(2026, 1, 6));
    }

    @Test
    void generate_lastInstallmentAbsorbsRoundingRemainderSoTotalMatchesPrincipalExactly() {
        // 1000 / 3 does not divide evenly
        Loan loan = loan(TenureType.MONTHS, 3, new BigDecimal("1000.00"), LocalDate.now());

        List<Installment> schedule = generator.generate(loan);

        BigDecimal total = schedule.stream().map(Installment::getAmountDue).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(total).isEqualByComparingTo("1000.00");

        // first two are the rounded per-installment amount; the last absorbs the remainder
        assertThat(schedule.get(0).getAmountDue()).isEqualByComparingTo("333.3333");
        assertThat(schedule.get(1).getAmountDue()).isEqualByComparingTo("333.3333");
        assertThat(schedule.get(2).getAmountDue()).isEqualByComparingTo("333.3334");
    }

    @Test
    void generate_singlePeriod_wholeAmountInOneInstallment() {
        Loan loan = loan(TenureType.MONTHS, 1, new BigDecimal("500.00"), LocalDate.now());

        List<Installment> schedule = generator.generate(loan);

        assertThat(schedule).hasSize(1);
        assertThat(schedule.get(0).getAmountDue()).isEqualByComparingTo("500.00");
    }

    private Loan loan(TenureType tenureType, int tenureValue, BigDecimal principal, LocalDate originationDate) {
        Customer customer = Customer.builder().id(UUID.randomUUID()).fullName("Jane").email("jane@x.com")
                .createdAt(Instant.now()).build();
        Product product = Product.builder().id(UUID.randomUUID()).name("Installment Product")
                .tenureType(tenureType).tenureValue(tenureValue).installment(true)
                .createdAt(Instant.now()).build();
        return Loan.builder()
                .id(UUID.randomUUID()).customer(customer).product(product)
                .principal(principal).originationDate(originationDate)
                .dueDate(tenureType == TenureType.MONTHS
                        ? originationDate.plusMonths(tenureValue) : originationDate.plusDays(tenureValue))
                .createdAt(Instant.now()).build();
    }
}
