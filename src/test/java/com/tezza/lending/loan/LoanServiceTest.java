package com.tezza.lending.loan;

import com.tezza.lending.common.BillingCycleType;
import com.tezza.lending.common.FeeCalculationMethod;
import com.tezza.lending.common.FeeType;
import com.tezza.lending.common.LoanState;
import com.tezza.lending.common.NotificationEventType;
import com.tezza.lending.common.TenureType;
import com.tezza.lending.common.exception.BusinessException;
import com.tezza.lending.common.exception.InvalidStateTransitionException;
import com.tezza.lending.customer.Customer;
import com.tezza.lending.customer.service.CustomerService;
import com.tezza.lending.loan.dto.LoanDTO.*;
import com.tezza.lending.loan.exception.LoanNotFoundException;
import com.tezza.lending.loan.service.FeeCalculationEngine;
import com.tezza.lending.loan.service.InstallmentScheduleGenerator;
import com.tezza.lending.loan.service.LoanService;
import com.tezza.lending.loan.service.LoanStateManager;
import com.tezza.lending.notification.service.NotificationService;
import com.tezza.lending.product.FeeConfig;
import com.tezza.lending.product.Product;
import com.tezza.lending.product.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LoanServiceTest {

    @Mock
    private LoanRepository loanRepository;

    @Mock
    private BillingCycleRepository billingCycleRepository;

    @Mock
    private CustomerService customerService;

    @Mock
    private ProductService productService;

    @Mock
    private AppliedFeeRepository appliedFeeRepository;

    @Mock
    private NotificationService notificationService;

    private LoanService loanService;

    private Customer customer;
    private Product lumpSumProduct;
    private Product installmentProduct;

    @BeforeEach
    void setUp() {
        loanService = new LoanService(
                loanRepository,
                billingCycleRepository,
                customerService,
                productService,
                new FeeCalculationEngine(appliedFeeRepository),
                new InstallmentScheduleGenerator(),
                new LoanStateManager(),
                notificationService);

        customer = Customer.builder().id(UUID.randomUUID()).fullName("Jane").email("jane@x.com")
                .createdAt(Instant.now()).build();

        lumpSumProduct = Product.builder()
                .id(UUID.randomUUID()).name("30 Day Advance")
                .tenureType(TenureType.DAYS).tenureValue(30).installment(false)
                .createdAt(Instant.now()).build();
        lumpSumProduct.addFeeConfig(FeeConfig.builder().id(UUID.randomUUID())
                .feeType(FeeType.SERVICE).calcMethod(FeeCalculationMethod.PERCENTAGE)
                .value(new BigDecimal("2.5")).build());

        installmentProduct = Product.builder()
                .id(UUID.randomUUID()).name("3 Month Installment Loan")
                .tenureType(TenureType.MONTHS).tenureValue(3).installment(true)
                .createdAt(Instant.now()).build();

        lenient().when(loanRepository.save(any(Loan.class))).thenAnswer(inv -> {
            Loan l = inv.getArgument(0);
            if (l.getId() == null) l.setId(UUID.randomUUID());
            if (l.getCreatedAt() == null) l.setCreatedAt(Instant.now());
            return l;
        });
    }

    @Test
    void disburseLoan_reservesLimitAndAppliesServiceFee() {
        DisburseLoanRequest request = new DisburseLoanRequest(
                customer.getId(), lumpSumProduct.getId(), new BigDecimal("10000.00"), null);

        when(customerService.findCustomerById(customer.getId())).thenReturn(customer);
        when(productService.findProductWithFeesById(lumpSumProduct.getId())).thenReturn(lumpSumProduct);

        LoanResponse response = loanService.disburseLoan(request);

        verify(customerService).reserveLoanLimit(customer.getId(), new BigDecimal("10000.00"));
        verify(notificationService).notify(any(Loan.class), eq(NotificationEventType.LOAN_CREATED));
        assertThat(response.state()).isEqualTo(LoanState.OPEN);
        assertThat(response.appliedFees()).hasSize(1);
        assertThat(response.appliedFees().get(0).feeType()).isEqualTo(FeeType.SERVICE);
        // 2.5% of 10000.00
        assertThat(response.appliedFees().get(0).amount()).isEqualByComparingTo("250.0000");
        assertThat(response.dueDate()).isEqualTo(LocalDate.now().plusDays(30));
    }

    @Test
    void disburseLoan_installmentProduct_generatesSchedule() {
        DisburseLoanRequest request = new DisburseLoanRequest(
                customer.getId(), installmentProduct.getId(), new BigDecimal("9000.00"), null);

        when(customerService.findCustomerById(customer.getId())).thenReturn(customer);
        when(productService.findProductWithFeesById(installmentProduct.getId())).thenReturn(installmentProduct);

        LoanResponse response = loanService.disburseLoan(request);

        assertThat(response.installments()).hasSize(3);
        assertThat(response.installments().stream().map(InstallmentResponse::amountDue)
                .reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("9000.00");
    }

    @Test
    void disburseLoan_propagatesLimitExceededAsBusinessException() {
        DisburseLoanRequest request = new DisburseLoanRequest(
                customer.getId(), lumpSumProduct.getId(), new BigDecimal("999999.00"), null);

        when(customerService.findCustomerById(customer.getId())).thenReturn(customer);
        when(productService.findProductWithFeesById(lumpSumProduct.getId())).thenReturn(lumpSumProduct);
        doThrow(new BusinessException("Requested amount exceeds available loan limit"))
                .when(customerService).reserveLoanLimit(customer.getId(), request.principal());

        assertThatThrownBy(() -> loanService.disburseLoan(request))
                .isInstanceOf(BusinessException.class);

        verifyNoInteractions(loanRepository);
    }

    @Test
    void disburseLoan_consolidatedBilling_reusesExistingCycle() {
        BillingCycle existingCycle = BillingCycle.builder()
                .id(UUID.randomUUID()).customer(customer)
                .cycleType(BillingCycleType.CONSOLIDATED)
                .consolidatedDueDate(LocalDate.now().plusDays(45))
                .build();

        DisburseLoanRequest request = new DisburseLoanRequest(
                customer.getId(), lumpSumProduct.getId(), new BigDecimal("5000.00"), BillingCycleType.CONSOLIDATED);

        when(customerService.findCustomerById(customer.getId())).thenReturn(customer);
        when(productService.findProductWithFeesById(lumpSumProduct.getId())).thenReturn(lumpSumProduct);
        when(billingCycleRepository.findByCustomerIdAndCycleType(customer.getId(), BillingCycleType.CONSOLIDATED))
                .thenReturn(Optional.of(existingCycle));

        LoanResponse response = loanService.disburseLoan(request);

        assertThat(response.dueDate()).isEqualTo(LocalDate.now().plusDays(45));
        verify(billingCycleRepository, never()).save(any());
    }

    @Test
    void disburseLoan_consolidatedBilling_createsCycleWhenNoneExists() {
        DisburseLoanRequest request = new DisburseLoanRequest(
                customer.getId(), lumpSumProduct.getId(), new BigDecimal("5000.00"), BillingCycleType.CONSOLIDATED);

        when(customerService.findCustomerById(customer.getId())).thenReturn(customer);
        when(productService.findProductWithFeesById(lumpSumProduct.getId())).thenReturn(lumpSumProduct);
        when(billingCycleRepository.findByCustomerIdAndCycleType(customer.getId(), BillingCycleType.CONSOLIDATED))
                .thenReturn(Optional.empty());
        when(billingCycleRepository.save(any(BillingCycle.class))).thenAnswer(inv -> {
            BillingCycle bc = inv.getArgument(0);
            bc.setId(UUID.randomUUID());
            return bc;
        });

        LoanResponse response = loanService.disburseLoan(request);

        assertThat(response.dueDate()).isEqualTo(LocalDate.now().plusDays(30));
        verify(billingCycleRepository).save(any(BillingCycle.class));
    }

    @Test
    void repay_lumpSum_fullRepayment_closesLoanAndReleasesLimit() {
        Loan loan = lumpSumLoan(new BigDecimal("1000.00"), LoanState.OPEN);
        when(loanRepository.findByIdWithDetails(loan.getId())).thenReturn(Optional.of(loan));

        LoanResponse response = loanService.repay(loan.getId(), new RepayLoanRequest(new BigDecimal("1000.00")));

        assertThat(response.state()).isEqualTo(LoanState.CLOSED);
        assertThat(response.outstandingBalance()).isEqualByComparingTo("0.00");
        verify(customerService).releaseLoanLimit(customer.getId(), new BigDecimal("1000.00"));
        verify(notificationService).notify(any(Loan.class), eq(NotificationEventType.REPAYMENT_RECEIVED));
        verify(notificationService).notify(any(Loan.class), eq(NotificationEventType.LOAN_CLOSED));
    }

    @Test
    void repay_partialRepayment_staysOpen() {
        Loan loan = lumpSumLoan(new BigDecimal("1000.00"), LoanState.OPEN);
        when(loanRepository.findByIdWithDetails(loan.getId())).thenReturn(Optional.of(loan));

        LoanResponse response = loanService.repay(loan.getId(), new RepayLoanRequest(new BigDecimal("400.00")));

        assertThat(response.state()).isEqualTo(LoanState.OPEN);
        assertThat(response.outstandingBalance()).isEqualByComparingTo("600.00");
        verify(customerService, never()).releaseLoanLimit(any(), any());
        verify(notificationService).notify(any(Loan.class), eq(NotificationEventType.REPAYMENT_RECEIVED));
        verify(notificationService, never()).notify(any(Loan.class), eq(NotificationEventType.LOAN_CLOSED));
    }

    @Test
    void repay_installmentLoan_marksInstallmentsPaidInSequenceAsFundsAllow() {
        Loan loan = installmentLoan(new BigDecimal("900.00"), 3); // 300/300/300

        when(loanRepository.findByIdWithDetails(loan.getId())).thenReturn(Optional.of(loan));

        LoanResponse response = loanService.repay(loan.getId(), new RepayLoanRequest(new BigDecimal("650.00")));

        assertThat(response.installments().get(0).paid()).isTrue();
        assertThat(response.installments().get(1).paid()).isTrue();
        assertThat(response.installments().get(2).paid()).isFalse();
        assertThat(response.state()).isEqualTo(LoanState.OPEN);
    }

    @Test
    void repay_rejectsWhenLoanAlreadyClosed() {
        Loan loan = lumpSumLoan(new BigDecimal("1000.00"), LoanState.CLOSED);
        when(loanRepository.findByIdWithDetails(loan.getId())).thenReturn(Optional.of(loan));

        assertThatThrownBy(() -> loanService.repay(loan.getId(), new RepayLoanRequest(new BigDecimal("100.00"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("CLOSED");

        verify(loanRepository, never()).save(any());
    }

    @Test
    void cancelLoan_transitionsAndReleasesLimit() {
        Loan loan = lumpSumLoan(new BigDecimal("1000.00"), LoanState.OPEN);
        when(loanRepository.findByIdWithDetails(loan.getId())).thenReturn(Optional.of(loan));

        LoanResponse response = loanService.cancelLoan(loan.getId());

        assertThat(response.state()).isEqualTo(LoanState.CANCELLED);
        verify(customerService).releaseLoanLimit(customer.getId(), new BigDecimal("1000.00"));
    }

    @Test
    void writeOffLoan_fromOverdue_doesNotReleaseLimit() {
        Loan loan = lumpSumLoan(new BigDecimal("1000.00"), LoanState.OVERDUE);
        when(loanRepository.findByIdWithDetails(loan.getId())).thenReturn(Optional.of(loan));

        LoanResponse response = loanService.writeOffLoan(loan.getId());

        assertThat(response.state()).isEqualTo(LoanState.WRITTEN_OFF);
        verify(customerService, never()).releaseLoanLimit(any(), any());
        verify(notificationService).notify(any(Loan.class), eq(NotificationEventType.LOAN_WRITTEN_OFF));
    }

    @Test
    void writeOffLoan_fromOpen_isRejectedByStateMachine() {
        Loan loan = lumpSumLoan(new BigDecimal("1000.00"), LoanState.OPEN);
        when(loanRepository.findByIdWithDetails(loan.getId())).thenReturn(Optional.of(loan));

        assertThatThrownBy(() -> loanService.writeOffLoan(loan.getId()))
                .isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void getLoan_throwsWhenNotFound() {
        UUID id = UUID.randomUUID();
        when(loanRepository.findByIdWithDetails(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> loanService.getLoan(id))
                .isInstanceOf(LoanNotFoundException.class);
    }

    private Loan lumpSumLoan(BigDecimal principal, LoanState state) {
        return Loan.builder()
                .id(UUID.randomUUID()).customer(customer).product(lumpSumProduct)
                .principal(principal).state(state)
                .originationDate(LocalDate.now()).dueDate(LocalDate.now().plusDays(30))
                .createdAt(Instant.now()).build();
    }

    private Loan installmentLoan(BigDecimal principal, int periods) {
        Loan loan = Loan.builder()
                .id(UUID.randomUUID()).customer(customer).product(installmentProduct)
                .principal(principal).state(LoanState.OPEN)
                .originationDate(LocalDate.now()).dueDate(LocalDate.now().plusMonths(periods))
                .createdAt(Instant.now()).build();
        BigDecimal per = principal.divide(BigDecimal.valueOf(periods));
        for (int i = 1; i <= periods; i++) {
            loan.addInstallment(Installment.builder()
                    .id(UUID.randomUUID()).sequence(i).amountDue(per)
                    .dueDate(LocalDate.now().plusMonths(i)).paid(false).build());
        }
        return loan;
    }
}
